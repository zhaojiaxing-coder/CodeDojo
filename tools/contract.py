"""ACM 模板契约体检（**只读**：不写库、不联网、不编译 Java）。

为什么只能「反推」而不是直接读参数类型
--------------------------------------
判题契约真正需要的信息是参数**类型序列**，但它只存在于 import 运行时的
``parse.param_types(meta)``（``import.py:68``），从未落库——``store.upsert_question``
只写 ``input_format`` 与 ``main_template`` 两列。这正是 design-review 里
「138/304 模板编译不过」无法复现的原因。本脚本能用的证据只有这两列，往回推的支点是
convert.py 自身的两处硬编码：

1. ``main_template`` 把 ``DESERIALIZE[t]`` **逐字**拼进 main 方法体（片段内部与片段
   之间都是同样的 8 空格缩进），所以在空白归一化之后，模板 ↔ 类型序列是一个可以贪心
   还原的对应关系；每个片段声明哪些变量名也是确定的。
2. ``input_format`` 用 ``FORMAT.get(t, f"输入参数（类型 {t}）。")``——只有**不在
   DESERIALIZE 里**的类型才会用到这条兜底文案，而且文案里印着类型名本身。于是
   「被 ``if DESERIALIZE.get(t)`` 静默丢掉的参数」在 input_format 里留了指纹。

代价（必须知道的边界）：判定的是「模板是否等于生成器会产出的东西」。管理员手改过
模板、或模板不再逐字来自 DESERIALIZE 时，重复声明那条规则会看不见（宁可漏报不误报）。
所以 ``NO_PARAMS_PARSED`` 的 severity 是 ``needs_review`` 而不是 ``silent_wa``。

刻意**没有**用的一条规则：「input_format 行数 > 模板里的读取语句数 ⇒ 有参数被丢」。
它看起来能补上上面那个盲区，但手改过的片段同样匹配不上，于是这条推断会把「只是被人
改过」误报成「静默丢参数」——在 silent_wa 这种最要命的标签上造假，比漏报更糟。

用法::

    cd tools && .venv/bin/python contract.py        # 读 CODEDOJO_DB_* 环境变量
"""
import re
import sys
from collections import Counter
from dataclasses import dataclass

import convert

DUP_PARAM_TYPE = "DUP_PARAM_TYPE"
MISSING_HELPER = "MISSING_HELPER"
UNSUPPORTED_TYPE_DROPPED = "UNSUPPORTED_TYPE_DROPPED"
NO_PARAMS_PARSED = "NO_PARAMS_PARSED"

# code → severity，一个 code 只有一种 severity；聚合输出也按这个顺序。
# UNSUPPORTED_TYPE_DROPPED 定成 silent_wa 是整份报告的重点：模板编译得过，只是永远
# 不读那个入参，判题必然 Wrong Answer——比编译失败更糟，因为在学生侧它是隐形的。
SEVERITY = {
    DUP_PARAM_TYPE: "compile_error",
    MISSING_HELPER: "compile_error",
    UNSUPPORTED_TYPE_DROPPED: "silent_wa",
    NO_PARAMS_PARSED: "needs_review",
}
_CODES = (DUP_PARAM_TYPE, MISSING_HELPER, UNSUPPORTED_TYPE_DROPPED, NO_PARAMS_PARSED)


@dataclass(frozen=True)
class Finding:
    code: str
    detail: str
    severity: str


def _finding(code: str, detail: str) -> Finding:
    return Finding(code=code, detail=detail, severity=SEVERITY[code])


# ---------------------------------------------------------------- 反推类型序列

def _norm(text: str) -> str:
    """把连续空白压成单个空格：DESERIALIZE 里有些值是相邻字面量拼出来的（内部没有
    换行），有些片段被 ``main_template`` 拼进模板时缩进被改过，逐字比较会漏。
    """
    return " ".join((text or "").split())


# 类型 → 归一化后的片段。空片段（DESERIALIZE.get 为假值）不可能被 main_template 写出。
_SNIPPET = {param_type: _norm(snippet) for param_type, snippet in convert.DESERIALIZE.items() if snippet}
# 最长优先：integer 的片段是 integer[] / string[] 片段的第一条语句，反过来（短优先）
# 会把一个 integer[] 误读成 integer 加一堆看不懂的东西。
_BY_LEN = sorted(_SNIPPET.items(), key=lambda item: -len(item[1]))


def emitted_types(main_template: str) -> list[str]:
    """按出现顺序还原 ``main_template(types)`` 到底写了哪些类型的读取语句（含重复）。

    只在归一化文本上做贪心最长匹配，认不出来的部分（scaffolding、被手改过的语句）
    逐字跳过，所以这个函数的结果永远是「模板里确实存在的片段」，不是猜测。
    """
    normalized = _norm(main_template)
    emitted: list[str] = []
    i = 0
    while i < len(normalized):
        for param_type, snippet in _BY_LEN:
            if normalized.startswith(snippet, i):
                emitted.append(param_type)
                i += len(snippet)
                break
        else:
            i += 1
    return emitted


# ---------------------------------------------------------- 变量名（重复声明）

_FOR_HEADER = re.compile(r"\bfor\s*\([^)]*\)")
# `类型 变量 =`。类型这段允许 int[][] / String[] / java.util.List<String> 这些写法。
_TYPED_DECL = re.compile(r"[A-Za-z_][\w.]*(?:\[\])*\s+([A-Za-z_]\w*)\s*=(?!=)")
# 一个声明语句里的后续声明符：`int match = sc.nextInt(), param_count = sc.nextInt();` 的 param_count。
# 漏了它，integer 与 integer[][] 同时出现时看不出两个 param_count 会撞名。
_MORE_DECL = re.compile(r",\s*([A-Za-z_]\w*)\s*=(?!=)")


def declared_vars(snippet: str) -> list[str]:
    """一段反序列化片段在 main 作用域里声明的变量名。

    ``for`` 头里的循环变量要剔掉：两个 ``for (int i = ...)`` 各自作用域只到循环结束，
    那是合法 Java，不是编译错误。
    """
    body = _FOR_HEADER.sub(" ", _norm(snippet))
    return ([match.group(1) for match in _TYPED_DECL.finditer(body)]
            + [match.group(1) for match in _MORE_DECL.finditer(body)])


def _duplicates(types: list[str]) -> list[tuple[str, list[str]]]:
    """返回 (撞名的变量, 声明它的类型序列)。

    规则是「同名变量被声明两次」而不是「同一类型出现两次」——生成器硬编码的是变量名
    （integer→n、long→n、integer[]→n/a、integer[][]→m/n/g、ListNode/TreeNode→arr），
    所以 integer + long 这种**不同类型**的组合同样编译不过。名字规则严格覆盖类型规则。
    """
    seen: dict[str, list[str]] = {}
    for param_type in types:
        for name in declared_vars(_SNIPPET[param_type]):
            seen.setdefault(name, []).append(param_type)
    return [(name, owner_types) for name, owner_types in seen.items() if len(owner_types) > 1]


# ----------------------------------------------------------- 缺失的 helper 方法

_NO_RECEIVER_CALL = re.compile(r"(?<![\w.])([A-Za-z_]\w*)\s*\(")
_JAVA_KEYWORDS = {"for", "if", "while", "switch", "do", "else", "return", "new", "catch"}

# convert.py 自己的片段调用了哪些「没有接收者的方法」——这些就是片段假定要存在、
# 而 main_template 从不输出的 helper（今天是 parseArray 与 build）。从 DESERIALIZE
# 反查而不是在这里硬编码名字，片段一改这里就跟着变。
HELPERS: tuple[str, ...] = tuple(sorted({
    match.group(1)
    for snippet in _SNIPPET.values()
    for match in _NO_RECEIVER_CALL.finditer(snippet)
    if match.group(1) not in _JAVA_KEYWORDS
}))


def _calls_helper(template: str, helper: str) -> bool:
    return re.search(r"(?<![\w.])" + re.escape(helper) + r"\s*\(", template) is not None


def _defines_helper(template: str, helper: str) -> bool:
    """定义与调用的区分靠结尾的 ``) {``：`= build(arr);` 是调用，
    ``private static ListNode build(int[] a) {`` 才是定义。
    """
    return (re.search(r"(?<![\w.])" + re.escape(helper) + r"\s*\([^;{]*\)\s*\{", template)
            is not None)


def _missing_helpers(template: str) -> list[str]:
    """模板里调用了、但整个模板没有定义的方法名。

    候选名字限定在 HELPERS（来自 convert.py 的片段），不看模板里的任意 `foo(`——
    否则 ``new StringBuilder()`` 这类合法调用也会被当成缺 helper。
    """
    return [helper for helper in HELPERS
            if _calls_helper(template, helper) and not _defines_helper(template, helper)]


# ------------------------------------------------------------ 被丢掉的参数类型

# convert.FORMAT 只对不在 DESERIALIZE 里的类型输出这条兜底文案，类型名就印在里面。
_FORMAT_FALLBACK = re.compile(r"输入参数（类型\s*([^）]+?)\s*）。")


def dropped_types(input_format: str | None) -> list[str]:
    """input_format 里那些「DESERIALIZE 不认、被 if 守卫丢掉」的参数类型。

    **按入参出现**，不去重：两个同为 double[] 的入参就是两个从来没被读取的参数，
    与「17 处参数出现」这个口径一致。兜底文案里印着类型名，但类型名相同的多行无法
    区分是第几个参数，所以 detail 里只报类型。
    """
    return [match.group(1).strip()
            for match in _FORMAT_FALLBACK.finditer(input_format or "")
            if match.group(1).strip() and match.group(1).strip() not in convert.DESERIALIZE]


def _param_count(input_format: str | None) -> int:
    """input_format 的行数 == 参数个数（convert.input_format 每个类型输出一行）。"""
    return len([line for line in (input_format or "").split("\n") if line.strip()])


# -------------------------------------------------------------------- 对外接口

def classify(main_template: str, input_format: str | None) -> list[Finding]:
    """判定一道题的 ACM 模板缺陷。入参就是 question 表的两个可观测列。

    返回顺序固定（先编译期错误、再静默 WA、最后待人工确认），调用方可直接打印。
    一道题可能同时命中多条：例如所有参数类型都不支持时，既会给每个类型一条
    UNSUPPORTED_TYPE_DROPPED，也会给一条 NO_PARAMS_PARSED（模板一行都没读）。
    """
    template = main_template or ""
    types = emitted_types(template)
    findings: list[Finding] = []

    for var, owners in _duplicates(types):
        findings.append(_finding(
            DUP_PARAM_TYPE,
            f"参数类型 {'、'.join(owners)} 的反序列化片段硬编码了同一个变量名 {var}，"
            f"它在同一个 main 作用域里被声明 {len(owners)} 次"
            f"→ Java 报「已在方法 main 中定义了变量 {var}」，编译失败。"))

    missing = _missing_helpers(template)
    if missing:
        # 报告「是哪类参数引入的」时优先用本题实际出现的类型；模板被改过、一段片段
        # 都对不上时（types 为空）才退回全量反查，至少还能说出 ListNode/TreeNode。
        pool = types or list(_SNIPPET)
        callers = sorted({param_type for param_type in pool
                          if any(_calls_helper(_SNIPPET[param_type], helper) for helper in missing)})
        findings.append(_finding(
            MISSING_HELPER,
            f"模板调用了未定义的 helper：{'、'.join(missing)}——它们由参数类型 "
            f"{'、'.join(callers) or '（未识别）'} 的片段引入，"
            f"但 convert.main_template 只往 main 方法体里写语句，从不输出这些方法"
            f"→ 找不到符号，编译失败。"))

    for param_type in dropped_types(input_format):
        findings.append(_finding(
            UNSUPPORTED_TYPE_DROPPED,
            f"参数类型 {param_type} 不在 convert.DESERIALIZE 里，被 main_template 的"
            f" `if DESERIALIZE.get(t)` 守卫整段丢弃：模板编译得过，但从不读取这个入参"
            f"（input_format 里的兜底行「输入参数（类型 {param_type}）。」就是它的存在证明）"
            f"→ 必然 Wrong Answer，且在学生侧完全隐形。"))

    if not types:
        param_count = _param_count(input_format)
        cause = (f"input_format 声明了 {param_count} 个入参，模板却一条读取语句都没有——"
                 f"这些类型全部不被 DESERIALIZE 支持"
                 if param_count else
                 "input_format 也是空的：可能题目本身无参数（设计类/文字题），"
                 "也可能 metaData 解析失败导致模板整个没生成")
        findings.append(_finding(
            NO_PARAMS_PARSED,
            f"模板只 new 了 Scanner 就直奔 TODO，没有读取任何输入。{cause}"
            f"→ 需人工确认（无参数的模板判题时永远读不到 stdin）。"))

    return findings


# ------------------------------------------------------------- 只读体检入口

_SQL = "SELECT slug, title, input_format, main_template FROM question ORDER BY id"


def scan(conn) -> list[tuple]:
    """只读扫描：显式开一个 READ ONLY 事务，任何写操作都会被服务端直接拒绝
    （errno 1792），最后 rollback——体检脚本不该有第二条路能改数据。
    """
    cursor = conn.cursor()
    cursor.execute("START TRANSACTION READ ONLY")
    try:
        cursor.execute(_SQL)
        return list(cursor.fetchall())
    finally:
        conn.rollback()


def summarize(rows: list[tuple]) -> tuple[int, Counter, Counter]:
    """把 (slug, title, input_format, main_template) 行汇成计数，纯函数、可单测。

    返回 ``(有缺陷的题数, code → 发现条数, code → 命中题数)``。两个计数器都要：
    一道题可能贡献多条同 code 的发现（三个 integer 参数撞两个变量名），只有
    「命中题数」能和 design-review 那种 138/304 的口径对表，「发现条数」才是
    修模板时要处理的符号个数。
    """
    findings: Counter[str] = Counter()
    problems: Counter[str] = Counter()
    broken = 0
    for _slug, _title, input_format, template in rows:
        found = classify(template, input_format)
        if not found:
            continue
        broken += 1
        findings.update(finding.code for finding in found)          # 发现条数：一处撞名算一条
        problems.update({finding.code for finding in found})        # 命中题数：一题只算一次
    return broken, findings, problems


def main() -> int:
    """数据源配置沿用 tools/ 的既有约定：store.connect() 读的那组 CODEDOJO_DB_*。

    发现缺陷本身不是错误，退出码只反映「这次体检有没有跑成」：连不上库/读不到表
    返回 1，正常出报告返回 0。
    """
    try:
        import store  # 只借它的连接入口（同一组环境变量与默认值），不调用任何写函数
    except ImportError as e:
        print(f"导入失败：{e}\n先装依赖：tools/.venv/bin/pip install -r tools/requirements.txt",
              file=sys.stderr)
        return 1
    try:
        conn = store.connect()
    except Exception as e:  # pymysql 的 OperationalError 等在连接失败时才出现
        print(f"连不上 MySQL（{type(e).__name__}: {e}）\n"
              f"检查 CODEDOJO_DB_HOST/PORT/USERNAME/PASSWORD/NAME 是否指向真实实例；"
              f"本脚本不会创建库或表。", file=sys.stderr)
        return 1
    try:
        rows = scan(conn)
    except Exception as e:
        print(f"读取 question 表失败（{type(e).__name__}: {e}）——只执行了 SELECT，"
              f"库里没有留下任何改动。", file=sys.stderr)
        return 1
    finally:
        conn.close()

    broken, found, problems = summarize(rows)
    print(f"question 表共 {len(rows)} 道题，其中 {broken} 道至少一条契约缺陷\n")
    for code in _CODES:
        print(f"{code:<26}{SEVERITY[code]:<15}"
              f"发现 {found.get(code, 0):>4} 处   命中 {problems.get(code, 0):>4} 题")
    return 0


if __name__ == "__main__":
    sys.exit(main())
