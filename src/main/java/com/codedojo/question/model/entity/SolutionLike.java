package com.codedojo.question.model.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 题解点赞；主键 (solution_id, user_id) 保证一人一赞。 */
@Data
@TableName("question_solution_like")
public class SolutionLike {
    private Long solutionId;
    private Long userId;
    private LocalDateTime createdAt;
}
