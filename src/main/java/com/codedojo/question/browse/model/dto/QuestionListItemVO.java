package com.codedojo.question.browse.model.dto;

import lombok.Data;

import java.util.List;

@Data
public class QuestionListItemVO {
    private Long id;
    private String frontendId;
    private String slug;
    private String title;
    private Integer difficulty;
    private Integer frequency;
    private String convertStatus;
    private List<String> tags;
    private String status;
    private boolean favorite;
}
