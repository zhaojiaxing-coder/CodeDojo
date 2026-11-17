package com.codedojo.question.judgecase.model.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/** 重审（re-audit）的结果。 */
@Data
public class ReAuditVO {

    private boolean dryRun;
    /** 重审落地后该题是否算「转换通过」。 */
    private boolean convertOk;
    private String currentConvertStatus;
    /** 内部用更直观的 target 命名，wire name 保持旧客户端兼容。 */
    @JsonProperty("projectedConvertStatus")
    private String targetConvertStatus;
    private String convertReason;
    /** 通过官方用例锚定的参考解条数（共识审计需要 ≥ 2）。 */
    private int anchoredReferences;
    /** 变更落地后整题处于 consensus / suspect 的 AI 用例数。 */
    private int consensusCount;
    private int suspectCount;
    private int casesToDisable;
    private int casesToEnable;
    private int expectedOutputRewrites;
    /** 真正会落库的变更明细；没有变化的用例不出现在这里。 */
    private List<JudgeCaseChangeVO> changes;
    /** 无法完成的环节及原因。 */
    private List<String> blockedReasons;

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class JudgeCaseChangeVO {
        private Long caseId;
        private Integer fromEnabled;
        private int toEnabled;
        private String fromConfidence;
        private String toConfidence;
        private String toExpectedOutput;
        private String reason;
    }
}
