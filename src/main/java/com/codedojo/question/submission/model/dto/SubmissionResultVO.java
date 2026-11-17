package com.codedojo.question.submission.model.dto;

import lombok.Data;

@Data
public class SubmissionResultVO {
    private Long judgeCaseId;
    /** 用例来源（official / ai / manual），仅用于在结果面板上标出「这不是题目自带的示例」。 */
    private String source;
    private String input;
    private String expected;
    private String verdict;
    private String actualOutput;
    private Long timeMs;
}
