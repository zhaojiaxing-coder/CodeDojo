package com.codedojo.model.entity.judge;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("submission")
public class Submission {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long userId;
    private Long questionId;
    private String code;
    private String language;
    /** queued / running / done */
    private String status;
    private String verdict;
    private Long timeMs;
    private Long memory;
    private String compileError;
    private Integer passedCount;
    private Integer totalCount;
    private LocalDateTime createdAt;
}
