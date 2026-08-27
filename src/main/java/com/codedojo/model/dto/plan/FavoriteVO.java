package com.codedojo.model.dto.plan;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class FavoriteVO {
    private Long questionId;
    private String slug;
    private String title;
    private Integer difficulty;
    private Integer frequency;
    private LocalDateTime createdAt;
}
