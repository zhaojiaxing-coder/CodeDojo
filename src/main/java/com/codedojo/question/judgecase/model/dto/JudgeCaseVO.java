package com.codedojo.question.judgecase.model.dto;

import lombok.Data;

@Data
public class JudgeCaseVO {
    private Long id;
    private String inputText;
    private String expectedOutput;
    private String source;
    private String confidence;
    private Integer enabled;
}
