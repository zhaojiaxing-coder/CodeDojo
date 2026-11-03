package com.codedojo.question.progress.model.dto;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class QuestionCollectionVO {
    private Long id;
    private String name;
    private String description;
    private Integer targetDays;
    private LocalDateTime createdAt;
    private long total;
    private long solved;
    private long daysElapsed;
    private long daysRemaining;
    private int donePct;
}
