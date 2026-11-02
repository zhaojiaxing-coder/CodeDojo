package com.codedojo.question.progress.model.dto;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class FavoriteVO {
    private Long id;
    private Long questionId;
    private String frontendId;
    private String slug;
    private String title;
    private Integer difficulty;
    private Integer frequency;
    private String status;
    private java.util.List<String> tags;
    private boolean favorite;
    private LocalDateTime createdAt;
}
