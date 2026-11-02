package com.codedojo.question.progress.model.dto;

import lombok.Data;

@Data
public class ProblemListItemVO {
    private Long questionId;
    private String slug;
    private String title;
    private Integer difficulty;
    private String status;
}
