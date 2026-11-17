package com.codedojo.question.solution.model.dto;

import lombok.Data;
import lombok.EqualsAndHashCode;

/** 题解详情：摘要字段 + 正文与代码。 */
@Data
@EqualsAndHashCode(callSuper = true)
public class SolutionVO extends SolutionSummaryVO {
    private String content;
    private String code;
}
