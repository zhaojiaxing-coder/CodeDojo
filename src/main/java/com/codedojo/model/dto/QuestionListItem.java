package com.codedojo.model.dto;

import lombok.Data;

import java.util.List;

@Data
public class QuestionListItem {
    private Long id;
    private String frontendId;
    private String slug;
    private String title;
    private Integer difficulty;
    private Integer frequency;
    private Integer heat;
    private String convertStatus;
    private List<String> tags;
    private String status;
    private boolean favorite;
}
