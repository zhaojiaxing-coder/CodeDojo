"""解析力扣 metaData 与官方示例。"""
import html
import re


def param_types(metadata: dict) -> list[str]:
    return [param["type"] for param in metadata.get("params", [])]


def method_name(metadata: dict) -> str:
    return metadata.get("name", "")


def official_examples(content: str) -> list[tuple[str, str]]:
    """从示例块解析 (输入, 期望输出)，兼容 <pre> 与 <div class=\"example-block\"> 两种结构。"""
    examples = []
    blocks = (re.findall(r"<pre>(.*?)</pre>", content, re.S)
              + re.findall(r'<div class="example-block"[^>]*>(.*?)</div>', content, re.S))
    for block in blocks:
        text = re.sub(r"<[^>]+>", "", block)
        text = html.unescape(text)
        match = re.search(
            r"(?:输入|Input)\s*[:：]?\s*(.*?)(?:输出|Output)\s*[:：]?\s*(.*?)(?:解释|Explanation|$)",
            text, re.S)
        if match:
            examples.append((match.group(1).strip(), match.group(2).strip()))
    return examples


def split_json_examples(json_examples: list[str]) -> list[list[str]]:
    """把 jsonExampleTestcases 按参数拆成每组用例的输入列表。"""
    # 每个元素是一组完整用例（可能多行多参数）；这里按行拆分
    return [example.split("\n") for example in json_examples]
