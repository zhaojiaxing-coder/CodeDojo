package com.codedojo.question.solution.model.dto;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 题解摘要：列表与「我的题解」用。
 *
 * <p>{@code unlocked=false} 表示当前用户还没通过这道题，正文不给；标题、作者和点赞数仍然公开，
 * 这样未解锁的人知道有题解存在，而不是看到一片空白。</p>
 */
@Data
public class SolutionSummaryVO {
    private Long id;
    private Long questionId;
    private String questionSlug;
    private String questionTitle;
    private String title;
    private String language;
    private Integer likeCount;
    private boolean liked;
    private boolean unlocked;
    private Long authorId;
    /** 作者已注销时为 null。 */
    private String authorName;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
