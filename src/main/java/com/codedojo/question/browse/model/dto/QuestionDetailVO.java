package com.codedojo.question.browse.model.dto;

import lombok.Data;

import java.util.List;

@Data
public class QuestionDetailVO {
    private Long id;
    private String frontendId;
    private String slug;
    private String title;
    private String contentHtml;
    private Integer difficulty;
    private Integer frequency;
    private String inputFormat;
    private String outputFormat;
    private String mainTemplate;
    private String convertStatus;
    private List<String> tags;
    private String status;
    private boolean favorite;
    private List<QuestionExampleVO> examples;
}
