package com.codedojo.question.judgecase.domain;

import java.util.List;
import java.util.Objects;

/** 一次「重审」的完整计划：先算清楚会发生什么，再由 ReAuditApplier 在一个事务里落地。 */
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

    /** 一条用例的变更。 */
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
