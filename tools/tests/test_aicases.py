import aicases

BRUTE = """import sys
def main():
    data = sys.stdin.read().split()
    a, b = int(data[0]), int(data[1])
    print(a + b)
if __name__ == "__main__":
    main()"""


def test_run_python():
    assert aicases.run_python(BRUTE, "1 2").strip() == "3"


def test_run_python_does_not_leak_environment(monkeypatch):
    # 被执行的代码可能来自 LLM（不可信输入）：环境里的密钥与数据库口令
    # 不能被一句 os.environ 原样拿走。隔离前这里会打印出哨兵值。
    monkeypatch.setenv("AICASES_CANARY", "secret-value")
    code = "import os\nprint(os.getenv('AICASES_CANARY', '<empty>'))"
    assert aicases.run_python(code, "").strip() == "<empty>"


def test_run_python_survives_without_host_environment():
    # PATH 之外一律不下发：即便调用方环境里没有任何变量，正常代码照样能跑
    code = "import sys\nprint(sys.version_info[0])"
    assert aicases.run_python(code, "").strip() == "3"


def test_matches_official_ok():
    assert aicases.matches_official(BRUTE, [("1 2", "3"), ("10 20", "30")])


def test_matches_official_fail():
    wrong = BRUTE.replace("a + b", "a * b")
    assert not aicases.matches_official(wrong, [("1 2", "3")])


def test_matches_official_vacuous_when_no_cases():
    # 无官方示例时真空通过（供无示例题补充 AI 用例）
    assert aicases.matches_official(BRUTE, [])


def test_normalize_trailing_whitespace():
    assert aicases.normalize("3  \n  ") == "3"
