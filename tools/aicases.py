"""AI 用例生成与验证：参考解必须先 AC 官方示例，暴力/优化解一致才采信（宁可少不能多）。"""
import os
import subprocess
import tempfile


def normalize(s: str) -> str:
    return "\n".join(line.rstrip() for line in (s or "").split("\n")).strip()


def run_python(code: str, stdin_text: str) -> str | None:
    """跑 Python 代码，返回 stdout；编译错/运行错/超时返回 None。"""
    with tempfile.TemporaryDirectory() as d:
        path = os.path.join(d, "main.py")
        with open(path, "w", encoding="utf-8") as f:
            f.write(code)
        try:
            p = subprocess.run(["python3", path], input=stdin_text,
                               capture_output=True, text=True, timeout=5)
            return p.stdout if p.returncode == 0 else None
        except subprocess.TimeoutExpired:
            return None


def matches_official(code: str, official_cases: list[tuple[str, str]]) -> bool:
    """参考解必须 AC 全部官方示例；无官方示例则视为通过（真空）。"""
    for inp, expected in official_cases:
        out = run_python(code, inp)
        if out is None or normalize(out) != normalize(expected):
            return False
    return True


def generate_ai_cases(conn, qid: int, slug: str, types: list[str],
                      official_cases: list[tuple[str, str]]) -> int:
    """生成并验证 AI 用例，写入 DB。返回新增条数。无 LLM key 或验证不过时静默跳过。"""
    if not os.getenv("LLM_API_KEY"):
        return 0
    import llm
    import store

    sols = llm.generate_solutions(slug)
    valid = {k: v for k, v in sols.items() if matches_official(v, official_cases)}
    # 暴力 + 优化必须都通过官方示例才可信（宁可少不能多）
    if len(valid) < 2:
        return 0

    added = 0
    for inp in llm.generate_inputs(slug, types):
        outs = {k: run_python(v, inp) for k, v in valid.items()}
        if any(o is None for o in outs.values()):
            continue
        norms = {k: normalize(o) for k, o in outs.items()}
        if len(set(norms.values())) == 1:
            store.insert_judge_case(conn, qid, inp, list(outs.values())[0], "ai", "consensus")
            added += 1
        # 输出不一致 → 丢弃
    return added
