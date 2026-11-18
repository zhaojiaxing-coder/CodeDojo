package com.codedojo.question.judgecase.model.dto;

import lombok.Data;

/** 管理端候选用例：带上题目定位信息，审核时不必再逐题翻页。 */
@Data
public class AdminCaseVO {
    private Long id;
    private String slug;
    private String questionTitle;
    private String inputText;
    private String expectedOutput;
    private String source;
    private String confidence;
    private Integer enabled;
}
