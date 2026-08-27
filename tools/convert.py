"""力扣类型 → 输入格式 + Main.java 模板。"""
import json
import re


def _strip_var_prefix(v: str) -> str:
    m = re.match(r"^\w+\s*=\s*(.+)$", v.strip())
    return m.group(1).strip() if m else v.strip()


def example_to_stdin(value: str, type_: str | None) -> str:
    """力扣示例值 → ACM stdin（形态 A）。type_ 为 None 表示多参数题，仅去前缀。"""
    v = _strip_var_prefix(value)
    if type_ is None:
        return v
    if type_ in ("string", "char") and v.startswith('"') and v.endswith('"'):
        return v[1:-1]
    if type_ in ("integer[]", "string[]"):
        arr = json.loads(v)
        return f"{len(arr)}\n" + " ".join(str(x) for x in arr)
    if type_ == "integer[][]":
        arr = json.loads(v)
        m = len(arr)
        n = len(arr[0]) if arr else 0
        return f"{m} {n}\n" + "\n".join(" ".join(str(x) for x in row) for row in arr)
    return v  # integer/ListNode/TreeNode/boolean/double 原样

# 每种类型对应的 stdin 反序列化片段（ACM 形态 A）
DESERIALIZE = {
    "string": "String s = sc.nextLine();",
    "integer": "int n = sc.nextInt();",
    "long": "long n = sc.nextLong();",
    "double": "double d = sc.nextDouble();",
    "boolean": "boolean b = sc.nextBoolean();",
    "integer[]": ("int n = sc.nextInt();\n        int[] a = new int[n];\n"
                  "        for (int i = 0; i < n; i++) a[i] = sc.nextInt();"),
    "string[]": ("int n = sc.nextInt(); sc.nextLine();\n"
                 "        String[] a = sc.nextLine().split(\" \");"),
    "integer[][]": ("int m = sc.nextInt(), n = sc.nextInt();\n"
                    "        int[][] g = new int[m][n];\n"
                    "        for (int i = 0; i < m; i++) for (int j = 0; j < n; j++) g[i][j] = sc.nextInt();"),
    "ListNode": "int[] arr = parseArray(sc.nextLine()); ListNode head = build(arr);",
    "TreeNode": "Integer[] arr = parseArray(sc.nextLine()); TreeNode root = build(arr);",
}

# 每种类型的中文输入格式描述
FORMAT = {
    "string": "单行输入一个字符串 s。",
    "integer": "单行输入一个整数 n。",
    "long": "单行输入一个整数 n。",
    "double": "单行输入一个浮点数。",
    "boolean": "单行输入一个布尔值。",
    "integer[]": "第一行一个整数 n，第二行 n 个空格分隔的整数。",
    "string[]": "第一行一个整数 n，第二行 n 个空格分隔的字符串。",
    "integer[][]": "第一行两个整数 m n，接下来 m 行每行 n 个整数。",
    "ListNode": "单行输入链表序列，如 [1,2,3]。",
    "TreeNode": "单行输入层序序列，如 [1,2,3,null,null,4,5]。",
}


def input_format(types: list[str]) -> str:
    return "\n".join(FORMAT.get(t, f"输入参数（类型 {t}）。") for t in types)


def main_template(types: list[str]) -> str:
    reads = "\n        ".join(DESERIALIZE.get(t, "") for t in types if DESERIALIZE.get(t))
    return (
        "import java.util.*;\n\n"
        "public class Main {\n"
        "    public static void main(String[] args) {\n"
        "        Scanner sc = new Scanner(System.in);\n"
        f"        {reads}\n"
        "        // TODO: 在这里实现你的算法\n"
        "        System.out.println(/* 结果 */);\n"
        "    }\n"
        "}\n"
    )
