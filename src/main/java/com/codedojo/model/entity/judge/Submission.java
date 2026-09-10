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
    /** 用户代码的结果（平台侧失败时为 null），与 failureReason 互斥 */
    private String verdict;
    /** 平台侧没能产出结果的原因（正常判题时为 null） */
    private String failureReason;
    private Long timeMs;
    private String compileError;
    private Integer passedCount;
    private Integer totalCount;
    private LocalDateTime createdAt;
}
