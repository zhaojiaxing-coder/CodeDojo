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
    metadata = {"name": "lengthOfLongestSubstring",
            "params": [{"name": "s", "type": "string"}],
            "return": {"type": "integer"}}
    assert param_types(metadata) == ["string"]


def test_method_name():
    assert method_name({"name": "twoSum", "params": []}) == "twoSum"


def test_official_examples():
    examples = official_examples(CONTENT)
    assert examples[0] == ('s = "abcabcbb"', "3")
    assert examples[1] == ('s = "bbbbb"', "1")


def test_official_examples_example_block():
    content = """<div class="example-block">
<p><strong>输入：</strong><span class="example-io">root = [1,null,2,3]</span></p>
<p><strong>输出：</strong><span class="example-io">[1,2,3]</span></p>
</div>"""
    examples = official_examples(content)
    assert examples[0] == ("root = [1,null,2,3]", "[1,2,3]")


def test_official_examples_multiline_no_colon():
    content = """<pre>
<strong>输入</strong>
["LRUCache", "put"]
[[2], [1, 1]]
<strong>输出</strong>
[null, null]
</pre>"""
    examples = official_examples(content)
    assert examples[0][0].startswith('["LRUCache"')
    assert examples[0][1] == "[null, null]"
