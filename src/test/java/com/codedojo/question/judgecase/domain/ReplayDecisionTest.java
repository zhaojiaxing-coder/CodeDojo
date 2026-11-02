package com.codedojo.question.judgecase.domain;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 转换状态判定（纯函数，不依赖 Spring/MySQL/编译器）。
 *
 * <p>判定依据**只有参考解**：起步模板是给编辑器用的空骨架，拿它当 oracle 会让几乎每道题
 * 都判成「待修复」，而那是不可恢复的（判题拒绝非 ok 的题目，Java 侧又没有编辑题目的端点）。
 */
class ReplayDecisionTest {

    @Test
    @DisplayName("没有官方用例 → 不写 convert_status：既不判通过，也不锁死题目")
    void noOfficialCasesLeavesStatusUntouched() {
        ReplayDecision decision = ReplayDecision.noOfficialCases();

        assertThat(decision.converted()).isFalse();
        assertThat(decision.convertStatus()).isNull();
        assertThat(decision.reason()).contains("没有官方用例");
    }

    @Test
    @DisplayName("参考解不足 2 条 → 不写 convert_status，理由里说清差多少")
    void insufficientReferencesLeavesStatusUntouched() {
        for (int anchored = 0; anchored < 2; anchored++) {
            ReplayDecision decision = ReplayDecision.noUsableOracle(anchored);

            assertThat(decision.converted()).as("anchored=%s", anchored).isFalse();
            assertThat(decision.convertStatus()).as("anchored=%s", anchored).isNull();
            assertThat(decision.reason()).as("anchored=%s", anchored).contains("参考解");
        }
    }

    @Test
    @DisplayName("参考解齐了且都通过官方用例 → ok")
    void enoughReferencesIsOk() {
        ReplayDecision decision = ReplayDecision.oraclePassed(3);

        assertThat(decision.converted()).isTrue();
        assertThat(decision.convertStatus()).isEqualTo(ReplayDecision.CONVERT_OK);
        assertThat(decision.reason()).contains("3 条参考解");
    }
}
