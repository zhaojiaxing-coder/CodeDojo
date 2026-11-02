package com.codedojo.question.judgecase.model.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 重审（re-audit）的结果。
 *
 * <p>默认是 dry-run：{@code dryRun=true} 时只报告「会发生什么」，一列都不写。
 * 真要落地必须显式传 {@code dryRun=false}。
 *
 * <p>{@code projectedConvertStatus} 为 {@code null} 表示这一列不会被改动
 * （题目没有官方用例时即如此：既不该判通过，也没有理由把它锁死）。
 */
@Data
public class ReAuditVO {

    private boolean dryRun;
    /** 投影后该题是否算「转换通过」。 */
    private boolean convertOk;
    private String currentConvertStatus;
    private String projectedConvertStatus;
    private String convertReason;
    /** 通过官方用例锚定的参考解条数（共识审计需要 ≥ 2）。 */
    private int anchoredReferences;
    /** 投影后整题处于 consensus / suspect 的 AI 用例数。 */
    private int consensusCount;
    private int suspectCount;
    private int casesToDisable;
    private int casesToEnable;
    private int expectedOutputRewrites;
    /** 真正会落库的变更明细；没有变化的用例不出现在这里。 */
    private List<ChangeVO> changes;
    /** 无法完成的环节及原因。 */
    private List<String> blockedReasons;

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ChangeVO {
        private Long caseId;
        private Integer fromEnabled;
        private int toEnabled;
        private String fromConfidence;
        private String toConfidence;
        private String toExpectedOutput;
        private String reason;
    }
}
