package com.codedojo.model.dto.judge;

import lombok.Data;

@Data
public class SubmissionResultVO {
    private Long testcaseId;
    private String input;
    private String expected;
    private String verdict;
    private String actualOutput;
    private Long timeMs;
}
