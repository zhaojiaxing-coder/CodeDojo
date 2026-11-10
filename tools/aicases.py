"""AI 用例生成与验证：参考解必须先 AC 官方示例，暴力/优化解一致才采信（宁可少不能多）。"""
import os
import shutil
import subprocess
import tempfile


def normalize(text: str) -> str:
    return "\n".join(line.rstrip() for line in (text or "").split("\n")).strip()


def run_python(code: str, stdin_text: str) -> str | None:
    """跑 Python 代码，返回 stdout；编译错/运行错/超时返回 None。

    <p><b>code 是不可信输入</b>：参考解由 LLM 生成（llm.generate_solutions），
    而 LLM 的输出可能被题目数据里的注入内容影响。这个函数在**开发者本机**执行它，
    因此与后端 ProcessExecutor 执行用户提交时是同一条原则：
    <ul>
      <li>环境变量清空，只留 PATH——否则 LLM_API_KEY、CODEDOJO_DB_PASSWORD
          等会被一句 os.environ 原样交给我们并不信任的代码；</li>
      <li>ulimit -f 限制单文件大小（64 MiB，按 1024 字节块折算；
          macOS 的 sh 按 512 字节块也只有 32 MiB，参考解写不了这么大的文件）；</li>
      <li>timeout=5 墙钟兜底（原有）。</li>
    </ul>
    """
    with tempfile.TemporaryDirectory() as work_dir:
        path = os.path.join(work_dir, "main.py")
        with open(path, "w", encoding="utf-8") as f:
            f.write(code)
        python = shutil.which("python3") or "python3"
        # 包一层 sh 做 ulimit；exec "$@" 保留 argv，代码内容不经过 shell 二次解析
        script = 'ulimit -f 65536; exec "$@"'
        try:
            process = subprocess.run(
                ["/bin/sh", "-c", script, "aicases-run", python, path],
                input=stdin_text,
                capture_output=True,
                text=True,
                timeout=5,
                env={"PATH": os.environ.get("PATH", "/usr/bin:/bin")})
            return process.stdout if process.returncode == 0 else None
        except subprocess.TimeoutExpired:
            return None


def matches_official(code: str, official_cases: list[tuple[str, str]]) -> bool:
    """参考解必须 AC 全部官方示例；无官方示例则视为通过（真空）。"""
    for input_text, expected in official_cases:
        output = run_python(code, input_text)
        if output is None or normalize(output) != normalize(expected):
            return False
    return True


def generate_ai_cases(conn, question_id: int, slug: str, types: list[str],
                      official_cases: list[tuple[str, str]]) -> int:
    """生成并验证 AI 用例，写入 DB。返回新增条数。无 LLM key 或验证不过时静默跳过。"""
    if not os.getenv("LLM_API_KEY"):
        return 0
    import llm
    import store

    solutions = llm.generate_solutions(slug)
    valid = {k: v for k, v in solutions.items() if matches_official(v, official_cases)}
    # 暴力 + 优化必须都通过官方示例才可信（宁可少不能多）
    if len(valid) < 2:
        return 0

    added = 0
    for input_text in llm.generate_inputs(slug, types):
        outputs = {k: run_python(v, input_text) for k, v in valid.items()}
        if any(output is None for output in outputs.values()):
            continue
        normalized = {k: normalize(output) for k, output in outputs.items()}
        if len(set(normalized.values())) == 1:
            store.insert_judge_case(conn, question_id, input_text, list(outputs.values())[0], "ai", "consensus")
            added += 1
        # 输出不一致 → 丢弃
    return added
