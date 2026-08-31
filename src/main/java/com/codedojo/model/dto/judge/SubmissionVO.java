package com.codedojo.model.dto.judge;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

@Data
public class SubmissionVO {
    private Long id;
    private Long questionId;
    private String slug;
    private String questionTitle;
    private String verdict;
    /** queued / running / done */
    private String status;
    private Long timeMs;
    private Long memory;
    private LocalDateTime createdAt;
    /** 仅详情接口返回完整代码；列表接口不返回。 */
    private String code;
    private List<SubmissionResultVO> results;
    /** 通过用例数 / 总用例数（详情接口） */
    private Integer passedCount;
    private Integer totalCount;
    /** 编译错误文本（CE 时） */
    private String compileError;
    /** 首个失败用例（非 AC），用于前端展示调试信息 */
    private SubmissionResultVO failedCase;
}
