"""解析力扣 metaData 与官方示例。"""
import html
import re


def param_types(meta: dict) -> list[str]:
    return [p["type"] for p in meta.get("params", [])]


def method_name(meta: dict) -> str:
    return meta.get("name", "")


def official_examples(content: str) -> list[tuple[str, str]]:
    """从题面 HTML 的 <pre>「输入/输出」块解析 (输入, 期望输出) 对，兼容中英文。"""
    out = []
    for block in re.findall(r"<pre>(.*?)</pre>", content, re.S):
        text = re.sub(r"<[^>]+>", "", block)
        text = html.unescape(text)
        m_in = re.search(r"(?:输入|Input)[:：]\s*(.+)", text)
        m_out = re.search(r"(?:输出|Output)[:：]\s*(.+)", text)
        if m_in and m_out:
            out.append((m_in.group(1).strip(), m_out.group(1).strip()))
    return out


def split_json_examples(json_examples: list[str]) -> list[list[str]]:
    """把 jsonExampleTestcases 按参数拆成每组用例的输入列表。"""
    # 每个元素是一组完整用例（可能多行多参数）；这里按行拆分
    return [e.split("\n") for e in json_examples]
