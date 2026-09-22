from convert import input_format, main_template


def test_input_format_scalar():
    assert input_format(["string"]) == "单行输入一个字符串 s。"


def test_input_format_array():
    format_desc = input_format(["integer[]"])
    assert "n" in format_desc and "整数" in format_desc


def test_main_template_has_deserialize():
    code = main_template(["string"])
    assert "public class Main" in code
    assert "Scanner" in code
    assert "sc.nextLine()" in code


def test_main_template_int_array():
    code = main_template(["integer[]"])
    assert "nextInt()" in code
