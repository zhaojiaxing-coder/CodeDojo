package com.codedojo.model.dto.question;

import lombok.Data;

@Data
public class QuestionQuery {
    private Integer page = 1;
    private Integer size = 20;
    private Integer difficulty;
    private String tag;
    private String search;
    private String status;
    private String sort = "frequency";
}
