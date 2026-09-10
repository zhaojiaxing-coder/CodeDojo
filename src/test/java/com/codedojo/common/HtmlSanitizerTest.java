package com.codedojo.common;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** BUG-004：题面 HTML 必须过白名单，脚本/事件/危险协议一律清掉。 */
class HtmlSanitizerTest {
    private final HtmlSanitizer sanitizer = new HtmlSanitizer();

    @Test
    void stripsScriptTagButKeepsText() {
        String clean = sanitizer.clean("<p>看这里</p><script>alert(document.cookie)</script>");

        assertThat(clean).doesNotContain("<script").doesNotContain("alert(");
        assertThat(clean).contains("看这里");
    }

    @Test
    void stripsEventHandlersAndStyleHacks() {
        String clean = sanitizer.clean("<p onclick=\"steal()\" onmouseover=\"x()\">正文</p>");

        assertThat(clean).doesNotContain("onclick").doesNotContain("onmouseover").doesNotContain("steal(");
        assertThat(clean).contains("正文");
    }

    @Test
    void stripsJavascriptAndDataProtocols() {
        String clean = sanitizer.clean(
                "<a href=\"javascript:alert(1)\">点我</a><img src=\"data:text/html;base64,PHNjcmlwdD4=\">");

        assertThat(clean).doesNotContain("javascript:").doesNotContain("data:text/html");
        assertThat(clean).contains("点我");
    }

    @Test
    void keepsProblemStatementMarkup() {
        String html = "<p>给定数组 <code>nums</code></p><pre><code>1 2</code></pre>"
                + "<ul><li>第一行</li></ul><strong>注意</strong>"
                + "<table><tr><td>a</td></tr></table>"
                + "<a href=\"https://leetcode.cn/problems/two-sum/\">原题</a>";

        String clean = sanitizer.clean(html);

        assertThat(clean).contains("<p>").contains("<code>").contains("<pre>")
                .contains("<li>").contains("<strong>").contains("<td>")
                .contains("https://leetcode.cn/problems/two-sum/");
    }

    @Test
    void handlesNullAndBlank() {
        assertThat(sanitizer.clean(null)).isEmpty();
        assertThat(sanitizer.clean("")).isEmpty();
    }
}
