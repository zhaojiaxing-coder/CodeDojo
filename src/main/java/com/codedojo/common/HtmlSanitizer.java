package com.codedojo.common;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.safety.Safelist;
import org.springframework.stereotype.Component;

/**
 * 题面 HTML 白名单清洗（BUG-004）：抓取来的题面会直接进前端 dangerouslySetInnerHTML，
 * 存储型 XSS 能偷走 localStorage 里的 JWT。在服务端出口统一清洗，
 * 覆盖所有写入来源（导入工具、历史数据、未来新增的入口）。
 */
@Component
public class HtmlSanitizer {

    /** 题面需要的标签；在 jsoup relaxed 基础上补上题解常用的上下标/删除线。 */
    private static final Safelist SAFELIST = Safelist.relaxed()
            .addTags("del", "ins", "hr", "sub", "sup");

    public String clean(String html) {
        if (html == null || html.isBlank()) {
            return "";
        }
        Document.OutputSettings output = new Document.OutputSettings().prettyPrint(false);
        return Jsoup.clean(html, "", SAFELIST, output);
    }
}
