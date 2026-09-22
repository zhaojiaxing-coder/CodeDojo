"""contract.classify 的纯单测：只有字符串夹具，不连库、不联网、不碰 Java。

夹具优先用 convert.main_template / convert.input_format 现拼——它们是纯字符串函数，
这样测试盯着的是**生成器真实输出**，而不是我想象中的输出。只有两处例外刻意手写成
字面量（干净模板那条、以及模板被人工修好那条），用来证明 classify 不依赖调用生成器。
"""
import re

import convert
from contract import (DUP_PARAM_TYPE, MISSING_HELPER, NO_PARAMS_PARSED,
                      UNSUPPORTED_TYPE_DROPPED, classify, emitted_types, summarize)

CLEAN_INT_TEMPLATE = """import java.util.*;

public class Main {
    public static void main(String[] args) {
        Scanner sc = new Scanner(System.in);
        int n = sc.nextInt();
        // TODO: 在这里实现你的算法
        System.out.println(/* 结果 */);
    }
}
"""


FIXED_TREE_TEMPLATE = """import java.util.*;

public class Main {
    public static void main(String[] args) {
        Scanner sc = new Scanner(System.in);
        Integer[] arr = parseArray(sc.nextLine()); TreeNode root = build(arr);
        // TODO: 在这里实现你的算法
        System.out.println(/* 结果 */);
    }

    private static Integer[] parseArray(String line) { return new Integer[0]; }

    private static TreeNode build(Integer[] a) { return null; }
}
"""


def codes(main_template: str, input_format: str | None) -> list[str]:
    return [f.code for f in classify(main_template, input_format)]


def gen(types: list[str]) -> tuple[str, str]:
    """生成器会往库里写什么，就喂给 classify 什么。"""
    return convert.main_template(types), convert.input_format(types)


def dup_vars(findings) -> list[str]:
    """从 DUP 描述里抽撞名变量，顺带钉住这条文案的形状（修模板的人靠它定位）。"""
    return sorted(re.search(r"中定义了变量 (\w+)", f.detail).group(1)
                  for f in findings if f.code == DUP_PARAM_TYPE)


def test_clean_single_int_template_has_no_findings():
    assert classify(CLEAN_INT_TEMPLATE, "单行输入一个整数 n。") == []


def test_two_params_of_same_type_duplicate_variable():
    template, format_desc = gen(["integer", "integer"])
    findings = classify(template, format_desc)
    assert [f.code for f in findings] == [DUP_PARAM_TYPE]
    assert findings[0].severity == "compile_error"
    assert "integer" in findings[0].detail and "n" in findings[0].detail


def test_collision_is_on_variable_name_not_only_on_type():
    # integer 与 long 是**不同**类型，但片段都硬编码了 n，照样编译不过
    template, format_desc = gen(["integer", "long"])
    assert dup_vars(classify(template, format_desc)) == ["n"]


def test_three_params_of_same_type_report_once_per_variable():
    template, format_desc = gen(["string", "string", "string"])
    assert dup_vars(classify(template, format_desc)) == ["s"]


def test_array_params_duplicate_both_names():
    # integer[] 与 string[] 片段同时声明 n 和 a → 两个变量各一条
    template, format_desc = gen(["integer[]", "string[]"])
    assert dup_vars(classify(template, format_desc)) == ["a", "n"]


def test_for_loop_counters_are_not_duplicates():
    # integer[][] 片段里有两个 for 头，i/j 作用域各自封闭；撞名的只有 m/n/g
    template, format_desc = gen(["integer[][]", "integer[][]"])
    assert dup_vars(classify(template, format_desc)) == ["g", "m", "n"]


def test_unsupported_type_is_dropped_silently():
    template, format_desc = gen(["integer", "double[]"])
    findings = classify(template, format_desc)
    assert [f.code for f in findings] == [UNSUPPORTED_TYPE_DROPPED]
    assert findings[0].severity == "silent_wa"
    assert "double[]" in findings[0].detail
    # 被丢掉的类型在模板里查无痕迹，只能从 input_format 的兜底文案反推
    assert emitted_types(template) == ["integer"]


def test_tree_node_template_calls_missing_helper():
    template, format_desc = gen(["TreeNode"])
    findings = classify(template, format_desc)
    assert [f.code for f in findings] == [MISSING_HELPER]
    assert findings[0].severity == "compile_error"
    for needle in ("parseArray", "build", "TreeNode"):
        assert needle in findings[0].detail


def test_list_node_and_tree_node_also_collide_on_arr():
    template, format_desc = gen(["ListNode", "TreeNode"])
    findings = classify(template, format_desc)
    assert [f.code for f in findings] == [DUP_PARAM_TYPE, MISSING_HELPER]
    assert dup_vars(findings) == ["arr"]


def test_all_params_dropped_also_reports_nothing_parsed():
    template, format_desc = gen(["double[]"])
    findings = classify(template, format_desc)
    assert [f.code for f in findings] == [UNSUPPORTED_TYPE_DROPPED, NO_PARAMS_PARSED]
    assert {f.severity for f in findings} == {"silent_wa", "needs_review"}


def test_empty_params_template_is_needs_review_only():
    template, format_desc = gen([])
    findings = classify(template, format_desc)
    assert [f.code for f in findings] == [NO_PARAMS_PARSED]
    assert findings[0].severity == "needs_review"
    assert emitted_types(template) == []


def test_null_columns_are_tolerated():
    # question.main_template / input_format 都可能整列 NULL
    assert [f.code for f in classify(None, None)] == [NO_PARAMS_PARSED]


def test_hand_fixed_template_with_helpers_defined_is_clean():
    # 管理员补上 helper 之后不该再报 MISSING_HELPER：判定看「调用+定义」，不看类型名
    assert classify(FIXED_TREE_TEMPLATE, convert.input_format(["TreeNode"])) == []


def test_plain_constructor_call_is_not_mistaken_for_missing_helper():
    # 学生侧/管理侧改出来的 StringBuilder 不能被报成缺 helper
    template = CLEAN_INT_TEMPLATE.replace(
        "// TODO: 在这里实现你的算法",
        "StringBuilder sb = new StringBuilder(); sb.append(n); System.out.print(sb);")
    assert codes(template, "单行输入一个整数 n。") == []


def test_every_supported_type_round_trips_alone():
    # 逐字匹配的前提：单参数模板必须能原样还原出类型，否则整份报告都不可信
    for t in convert.DESERIALIZE:
        template, format_desc = gen([t])
        assert emitted_types(template) == [t]
        assert set(codes(template, format_desc)) <= {MISSING_HELPER}


def test_two_dropped_params_count_twice():
    # 口径是「参数出现次数」：两个 double[] 入参 = 两个从来没被读取的参数
    template, format_desc = gen(["integer", "double[]", "double[]"])
    findings = [f for f in classify(template, format_desc) if f.code == UNSUPPORTED_TYPE_DROPPED]
    assert len(findings) == 2
    assert all(f.severity == "silent_wa" for f in findings)


def db_row(slug: str, title: str, types: list[str]) -> tuple:
    """按 contract._SQL 的列序造一行 question 表数据（input_format 在前）。"""
    template, format_desc = gen(types)
    return slug, title, format_desc, template


def test_summarize_separates_findings_from_problems():
    rows = [db_row("dup3", "三个整数", ["integer"] * 3),
            db_row("tree", "树", ["TreeNode"]),
            db_row("clean", "一个整数", ["integer"]),
            db_row("both", "链表加浮点", ["ListNode", "double[]"])]
    broken, findings, problems = summarize(rows)
    assert broken == 3                                     # 只有 3 题有缺陷
    assert findings[DUP_PARAM_TYPE] == 1                   # 三 int 只撞一个 n
    assert findings[MISSING_HELPER] == 2                   # tree + both
    assert findings[UNSUPPORTED_TYPE_DROPPED] == 1         # both 的 double[]
    assert findings[NO_PARAMS_PARSED] == 0
    assert problems[MISSING_HELPER] == 2
    assert set(findings) | set(problems) == {DUP_PARAM_TYPE, MISSING_HELPER,
                                             UNSUPPORTED_TYPE_DROPPED}
