"""调 LLM 生成 AI 边界输入 + 参考解（可替换的占位实现）。"""
import os


def generate_inputs(slug: str, types: list[str]) -> list[str]:
    """生成边界测试输入。未配置 LLM key 时返回空，不阻塞导入。"""
    if not os.getenv("LLM_API_KEY"):
        return []
    # TODO: 接入真实 LLM API（OpenAI 兼容），按 types 造边界/极端/空值/大范围输入
    return []


def generate_solutions(slug: str) -> dict:
    """生成参考解 {optimized, brute_force}。未配置 key 时返回空 dict。"""
    if not os.getenv("LLM_API_KEY"):
        return {}
    # TODO: 接入真实 LLM，生成优化解 + 暴力解（完整 Main.java）
    return {}
