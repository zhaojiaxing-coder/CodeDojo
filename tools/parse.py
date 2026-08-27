"""解析力扣 metaData 与官方示例。"""
import html
import re


def param_types(meta: dict) -> list[str]:
    return [p["type"] for p in meta.get("params", [])]


def method_name(meta: dict) -> str:
    return meta.get("name", "")


def official_examples(content: str) -> list[tuple[str, str]]:
    """从示例块解析 (输入, 期望输出)，兼容 <pre> 与 <div class=\"example-block\"> 两种结构。"""
    out = []
    blocks = (re.findall(r"<pre>(.*?)</pre>", content, re.S)
              + re.findall(r'<div class="example-block"[^>]*>(.*?)</div>', content, re.S))
    for block in blocks:
        text = re.sub(r"<[^>]+>", "", block)
        text = html.unescape(text)
        m = re.search(
            r"(?:输入|Input)\s*[:：]?\s*(.*?)(?:输出|Output)\s*[:：]?\s*(.*?)(?:解释|Explanation|$)",
            text, re.S)
        if m:
            out.append((m.group(1).strip(), m.group(2).strip()))
    return out


def split_json_examples(json_examples: list[str]) -> list[list[str]]:
    """把 jsonExampleTestcases 按参数拆成每组用例的输入列表。"""
    # 每个元素是一组完整用例（可能多行多参数）；这里按行拆分
    return [e.split("\n") for e in json_examples]
