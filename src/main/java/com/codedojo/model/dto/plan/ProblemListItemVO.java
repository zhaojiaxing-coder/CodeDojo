package com.codedojo.model.dto.plan;

import lombok.Data;

@Data
public class ProblemListItemVO {
    private Long questionId;
    private String slug;
    private String title;
    private Integer difficulty;
    private String status;
}
