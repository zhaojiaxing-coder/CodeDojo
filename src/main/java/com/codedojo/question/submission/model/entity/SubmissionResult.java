package com.codedojo.question.submission.model.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

@Data
@TableName("submission_result")
public class SubmissionResult {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long submissionId;
    private Long judgeCaseId;
    private String verdict;
    private String actualOutput;
    private Long timeMs;
}
