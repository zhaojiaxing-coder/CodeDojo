"""调 LLM 生成 AI 边界输入 + 参考解（暴力/优化）。OpenAI 兼容接口，未配 key 时返回空。"""
import json
import os

import requests


def _chat(messages, max_tokens=3000):
    api_key = os.getenv("LLM_API_KEY")
    if not api_key:
        return None
    base = os.getenv("LLM_BASE_URL", "https://api.openai.com/v1")
    model = os.getenv("LLM_MODEL", "gpt-4o-mini")
    response = requests.post(
        f"{base}/chat/completions",
        headers={"Authorization": f"Bearer {api_key}"},
        json={"model": model, "messages": messages, "max_tokens": max_tokens},
        timeout=90)
    response.raise_for_status()
    return response.json()["choices"][0]["message"]["content"]


def generate_inputs(slug: str, types: list[str]) -> list[str]:
    """生成边界测试输入（ACM stdin 格式），未配 key 返回空。"""
    reply = _chat([{"role": "user", "content": (
        f"你是 ACM 刷题平台的用例生成器。题目 {slug}，参数类型 {types}。\n"
        "请生成 5 个**边界测试输入**，覆盖：空值/最小值、单元素、最大范围、重复元素、随机数据。\n"
        "输入必须是 ACM stdin 格式（字符串不带引号；数组用『行数+空格分隔』）。\n"
        "每组输入之间用一行 --- 分隔。只输出输入，不要解释。")}])
    if not reply:
        return []
    segments = [segment.strip() for segment in reply.split("---") if segment.strip()]
    return segments[:6]


def generate_solutions(slug: str) -> dict:
    """生成 Python 参考解 {brute_force, optimized}，未配 key 返回空 dict。"""
    reply = _chat([{"role": "user", "content": (
        f"题目 {slug}。请生成两个**完整可运行**的 Python 程序（都从 stdin 读、向 stdout 写）：\n"
        "1. brute_force：暴力解法，明显正确但可能慢；\n"
        "2. optimized：优化解法。\n"
        "只输出 JSON：{\"brute_force\": \"代码\", \"optimized\": \"代码\"}，不要 Markdown、不要解释。")}])
    if not reply:
        return {}
    try:
        text = reply.strip()
        if text.startswith("```"):
            text = text.split("\n", 1)[1].rsplit("```", 1)[0]
        data = json.loads(text)
        return {k: v for k, v in data.items() if isinstance(v, str) and v.strip()}
    except Exception:
        return {}
