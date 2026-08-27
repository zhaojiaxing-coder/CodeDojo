package com.codedojo.model.dto.judge;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

@Data
public class SubmissionVO {
    private Long id;
    private Long questionId;
    private String slug;
    private String verdict;
    /** queued / running / done */
    private String status;
    private Long timeMs;
    private Long memory;
    private LocalDateTime createdAt;
    private String code;
    private List<SubmissionResultVO> results;
}
