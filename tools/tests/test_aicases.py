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
