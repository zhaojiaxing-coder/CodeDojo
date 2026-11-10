package com.codedojo.question.submission.model.dto;

import jakarta.validation.constraints.Pattern;
import lombok.Data;

/**
 * 全局提交记录的筛选与分页。
 *
 * <p>与 {@code QuestionQueryRequest} 同一形状：筛选条件进 URL，页码也在 URL 里，
 * 刷新与分享链接都能还原现场。</p>
 */
@Data
public class SubmissionQueryRequest {

    /**
     * 判定结果筛选：AC/WA/TLE/CE/RE/MLE/OLE/DLE，空串表示不限。
     *
     * <p>刻意不含平台侧失败（verdict 为空、failureReason 非空的那些提交）：
     * 那是「平台没跑成」而不是「你的代码没过」，混进同一个筛选维度会让人
     * 以为自己的代码出了问题。要看这些提交，用「不限」即可。</p>
     */
    @Pattern(regexp = "^$|AC|WA|TLE|CE|RE|MLE|OLE|DLE", message = "无效的判定结果")
    private String verdict = "";

    private Integer page = 1;

    private Integer size = 20;
}
