package com.codedojo.question.judgecase.domain;

import java.util.List;
import java.util.Objects;

/**
 * 一次「重审」的完整计划：先算清楚会发生什么，再由 {@link ReAuditApplier} 在一个事务里落地。
 *
 * <p>这是 re-audit 从「边算边写」改成「先算后写」的核心：{@code dryRun} 只是
 * 「算完不落地」，两种模式共用同一份计算，因此 dry-run 报出的结果与真跑结果必然一致，
 * 不会变成第二个真相源。
 *
 * @param currentConvertStatus   题目当前的 convert_status
 * @param targetConvertStatus 重审后的 convert_status；{@code null} 表示这一列不动
 * @param convertReason          为什么是这组变更（给人看的）
 * @param caseTransitions        每条 AI 用例的「现状 → 目标」，含没有变化的那些
 * @param anchoredReferences     通过官方用例锚定的参考解条数
 * @param blockedReasons         无法完成的环节及原因（例如锚定参考解不足）
 */
public record AuditPlan(Long questionId,
                        String currentConvertStatus,
                        String targetConvertStatus,
                        String convertReason,
                        List<JudgeCaseChange> caseTransitions,
                        int anchoredReferences,
                        List<String> blockedReasons) {

    public AuditPlan {
        caseTransitions = List.copyOf(caseTransitions);
        blockedReasons = List.copyOf(blockedReasons);
    }

    /**
     * 一条用例的变更。{@code toExpectedOutput} 为 {@code null} 表示期望输出不变；
     * {@code toConfidence} 为 {@code null} 表示置信度不变（参考解不足时不该伪造 suspect 证据）。
     */
    public record JudgeCaseChange(Long caseId,
                                 Integer fromEnabled,
                                 int toEnabled,
                                 String fromConfidence,
                                 String toConfidence,
                                 String fromExpectedOutput,
                                 String toExpectedOutput,
                                 String reason) {

        public boolean enabledChanges() {
            return fromEnabled == null || fromEnabled != toEnabled;
        }

        public boolean disables() {
            return fromEnabled != null && fromEnabled == 1 && toEnabled == 0;
        }

        public boolean enables() {
            return fromEnabled != null && fromEnabled == 0 && toEnabled == 1;
        }

        public boolean confidenceChanges() {
            return toConfidence != null && !Objects.equals(fromConfidence, toConfidence);
        }

        public boolean expectedOutputChanges() {
            return toExpectedOutput != null && !Objects.equals(fromExpectedOutput, toExpectedOutput);
        }

        /** 这一行是否真的会被写：三列都没变就不写。 */
        public boolean changes() {
            return enabledChanges() || confidenceChanges() || expectedOutputChanges();
        }
    }

    /** 只包含真正会落库的行——dry-run 给用户看的「会发生什么」。 */
    public List<JudgeCaseChange> changes() {
        return caseTransitions.stream().filter(JudgeCaseChange::changes).toList();
    }

    public boolean convertStatusChanges() {
        return targetConvertStatus != null && !targetConvertStatus.equals(currentConvertStatus);
    }

    public boolean converted() {
        return ReplayDecision.CONVERT_OK.equals(targetConvertStatus);
    }

    public int casesToDisable() {
        return (int) changes().stream().filter(JudgeCaseChange::disables).count();
    }

    public int casesToEnable() {
        return (int) changes().stream().filter(JudgeCaseChange::enables).count();
    }

    public int expectedOutputRewrites() {
        return (int) changes().stream().filter(JudgeCaseChange::expectedOutputChanges).count();
    }

    /** 变更落地后整题处于 consensus 的用例数（含本来就满足、无需变更的行）。 */
    public long targetCount(String confidence) {
        return caseTransitions.stream()
                .filter(change -> confidence.equals(change.toConfidence() == null ? change.fromConfidence() : change.toConfidence()))
                .count();
    }
}
