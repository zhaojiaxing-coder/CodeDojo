package com.codedojo.judgecase;

import com.codedojo.judgecase.ConsensusDecision.ReferenceRun;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** 共识自省判定（纯函数）。核心不变量：任何不确定都落回 suspect + 停用，绝不授信。 */
class ConsensusDecisionTest {

    @Test
    @DisplayName("锚定参考解少于 2 条 → 停用，但置信度保持不变（不伪造 suspect 证据）")
    void insufficientReferencesDisableWithoutRewritingConfidence() {
        for (int anchored = 0; anchored < 2; anchored++) {
            ConsensusDecision d = ConsensusDecision.of(anchored, List.of());

            assertThat(d.enabled()).as("anchored=%d", anchored).isZero();
            assertThat(d.confidence()).as("anchored=%d", anchored).isNull();
            assertThat(d.expectedOutput()).as("anchored=%d", anchored).isNull();
            assertThat(d.reason()).contains("参考解不足");
        }
    }

    @Test
    @DisplayName("全部锚定参考解输出一致 → 授信 consensus 并写入期望输出")
    void agreeingReferencesGrantConsensus() {
        ConsensusDecision d = ConsensusDecision.of(3, List.of(
                ReferenceRun.ok("42"), ReferenceRun.ok("42"), ReferenceRun.ok("42")));

        assertThat(d.confidence()).isEqualTo(CaseConfidence.CONSENSUS);
        assertThat(d.enabled()).isEqualTo(1);
        assertThat(d.expectedOutput()).isEqualTo("42");
    }

    @Test
    @DisplayName("有参考解跑挂（RE/TLE/CE） → suspect 且停用")
    void failingReferenceMakesItSuspect() {
        ConsensusDecision d = ConsensusDecision.of(2, List.of(
                ReferenceRun.ok("42"), ReferenceRun.failed()));

        assertThat(d.confidence()).isEqualTo(CaseConfidence.SUSPECT);
        assertThat(d.enabled()).isZero();
        assertThat(d.expectedOutput()).isNull();
        assertThat(d.reason()).contains("跑通");
    }

    @Test
    @DisplayName("参考解输出不一致 → suspect 且停用")
    void disagreeingReferencesMakeItSuspect() {
        ConsensusDecision d = ConsensusDecision.of(2, List.of(
                ReferenceRun.ok("42"), ReferenceRun.ok("43")));

        assertThat(d.confidence()).isEqualTo(CaseConfidence.SUSPECT);
        assertThat(d.enabled()).isZero();
        assertThat(d.reason()).contains("不一致");
    }

    @Test
    @DisplayName("运行结果条数与锚定数不符 → 一律 suspect（宁可少不能多）")
    void missingRunsAreSuspect() {
        ConsensusDecision d = ConsensusDecision.of(3, List.of(ReferenceRun.ok("42"), ReferenceRun.ok("42")));

        assertThat(d.confidence()).isEqualTo(CaseConfidence.SUSPECT);
        assertThat(d.enabled()).isZero();
        assertThat(d.reason()).contains("缺失");
    }

    @Test
    @DisplayName("多参考解重复输出同一种结果不会因为集合去重而被误判")
    void deduplicatedOutputsStillAgree() {
        ConsensusDecision d = ConsensusDecision.of(3, List.of(
                ReferenceRun.ok("same"), ReferenceRun.ok("same"), ReferenceRun.ok("same")));

        assertThat(d.enabled()).isEqualTo(1);
        assertThat(d.confidence()).isEqualTo(CaseConfidence.CONSENSUS);
    }
}
