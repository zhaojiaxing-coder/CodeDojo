package com.codedojo.question.solution.model.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/** 题解发布/编辑请求；正文为 Markdown 原文。 */
@Data
public class SolutionSaveRequest {

    @NotBlank(message = "标题不能为空")
    @Size(max = 128, message = "标题不能超过 128 字")
    private String title;

    @NotBlank(message = "正文不能为空")
    @Size(max = 20000, message = "正文不能超过 20000 字")
    private String content;

    /** 代码语言；没有代码时留空。 */
    @Size(max = 16, message = "语言名不合法")
    private String language;

    @Size(max = 20000, message = "代码不能超过 20000 字")
    private String code;
}
