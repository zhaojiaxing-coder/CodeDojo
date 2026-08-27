from parse import param_types, method_name, official_examples

CONTENT = """<p>给定一个字符串 s。</p>
<pre>
<strong>输入: </strong>s = "abcabcbb"
<strong>输出: </strong>3
</pre>
<pre>
<strong>输入: </strong>s = "bbbbb"
<strong>输出: </strong>1
</pre>"""


def test_param_types():
    meta = {"name": "lengthOfLongestSubstring",
            "params": [{"name": "s", "type": "string"}],
            "return": {"type": "integer"}}
    assert param_types(meta) == ["string"]


def test_method_name():
    assert method_name({"name": "twoSum", "params": []}) == "twoSum"


def test_official_examples():
    ex = official_examples(CONTENT)
    assert ex[0] == ('s = "abcabcbb"', "3")
    assert ex[1] == ('s = "bbbbb"', "1")
