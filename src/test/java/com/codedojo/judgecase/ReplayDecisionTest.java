package com.codedojo.judgecase;

import com.codedojo.model.enums.Verdict;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 回放校验判定（纯函数，不依赖 Spring/MySQL/编译器）。
 *
 * <p>这组测试是 re-audit 改造的地基：此前「该不该算转换通过」写死在
 * {@code ReplayValidator.validate()} 里，只能连着数据库一起测。
 */
class ReplayDecisionTest {

    @Test
    @DisplayName("没有官方用例时不写 convert_status：既不判通过，也不锁死题目")
    void noOfficialCasesLeavesStatusUntouched() {
        ReplayDecision d = ReplayDecision.of(false, true, Verdict.AC);

        assertThat(d.converted()).isFalse();
        assertThat(d.convertStatus()).isNull();
        assertThat(d.reason()).contains("没有官方用例");
    }

    @Test
    @DisplayName("缺起步模板 → 待修复")
    void missingTemplateIsBroken() {
        ReplayDecision d = ReplayDecision.of(true, false, Verdict.AC);

        assertThat(d.converted()).isFalse();
        assertThat(d.convertStatus()).isEqualTo(ReplayDecision.CONVERT_BROKEN);
        assertThat(d.reason()).contains("起步模板");
    }

    @Test
    @DisplayName("模板跑过全部官方用例 → ok")
    void passingTemplateIsOk() {
        ReplayDecision d = ReplayDecision.of(true, true, Verdict.AC);

        assertThat(d.converted()).isTrue();
        assertThat(d.convertStatus()).isEqualTo(ReplayDecision.CONVERT_OK);
    }

    @Test
    @DisplayName("模板 WA / CE / TLE 都算转换失败")
    void failingVerdictsAreBroken() {
        for (Verdict v : new Verdict[]{Verdict.WA, Verdict.CE, Verdict.TLE, Verdict.RE, Verdict.MLE}) {
            ReplayDecision d = ReplayDecision.of(true, true, v);

            assertThat(d.converted()).as("verdict=%s", v).isFalse();
            assertThat(d.convertStatus()).as("verdict=%s", v).isEqualTo(ReplayDecision.CONVERT_BROKEN);
            assertThat(d.reason()).as("verdict=%s", v).contains(v.name());
        }
    }

    @Test
    @DisplayName("平台侧错误（NO_TEST_CASE / SYSTEM_ERROR）绝不能被当成通过")
    void platformErrorsAreNeverOk() {
        for (Verdict v : new Verdict[]{Verdict.NO_TEST_CASE, Verdict.SYSTEM_ERROR, Verdict.CONVERT_BROKEN}) {
            ReplayDecision d = ReplayDecision.of(true, true, v);

            assertThat(d.converted()).as("verdict=%s", v).isFalse();
            assertThat(d.convertStatus()).as("verdict=%s", v).isEqualTo(ReplayDecision.CONVERT_BROKEN);
        }
    }
}
