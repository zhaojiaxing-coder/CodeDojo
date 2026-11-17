package com.codedojo.question.submission.model.dto;

import jakarta.validation.constraints.Pattern;
import lombok.Data;

/** 全局提交记录的筛选与分页。 */
@Data
public class SubmissionQueryRequest {

    /** 判定结果筛选：AC/WA/TLE/CE/RE/MLE/OLE/DLE，空串表示不限。 */
    @Pattern(regexp = "^$|AC|WA|TLE|CE|RE|MLE|OLE|DLE", message = "无效的判定结果")
    private String verdict = "";

    private Integer page = 1;

    private Integer size = 20;
}
