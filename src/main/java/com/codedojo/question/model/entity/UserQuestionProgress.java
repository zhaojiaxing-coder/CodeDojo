package com.codedojo.question.model.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

@Data
@TableName("question_status")
public class UserQuestionProgress {
    private Long userId;
    private Long questionId;
    private String status;
    private Long lastSubmissionId;
}
