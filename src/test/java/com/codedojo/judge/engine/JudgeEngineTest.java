package com.codedojo.judge.engine;

import com.codedojo.judge.executor.ProcessExecutor;
import com.codedojo.judge.executor.JudgeExecutor;
import com.codedojo.judge.JudgeInfrastructureException;
import com.codedojo.judge.language.JavaLanguage;
import com.codedojo.judge.model.CaseInput;
import com.codedojo.judge.model.ExecutionResult;
import com.codedojo.question.model.enums.FailureReason;
import com.codedojo.question.model.enums.Verdict;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JudgeEngineTest {
    @TempDir
    Path workDir;
    private JudgeEngine engine;

    @BeforeEach
    void setUp() {
        engine = new JudgeEngine(new ProcessExecutor(), workDir.toString(), new SimpleMeterRegistry(),
                JudgeEngine.BASELINE_COMPILE_TIMEOUT_MS, JudgeEngine.BASELINE_CASE_TIMEOUT_MS,
                JudgeEngine.BASELINE_RUN_TIMEOUT_MS, JudgeEngine.BASELINE_OUTPUT_BYTES);
    }

    private static final String AC_CODE = """
            import java.util.*;
            public class Main {
                public static void main(String[] args) {
                    Scanner sc = new Scanner(System.in);
                    int a = sc.nextInt(), b = sc.nextInt();
                    System.out.println(a + b);
                }
            }
            """;

    @Test
    void acWhenAllCasesMatch() {
        var report = engine.judge(new JavaLanguage(), AC_CODE,
                List.of(new CaseInput("1 2", "3"), new CaseInput("10 20", "30")));
        assertThat(report.verdict()).isEqualTo(Verdict.AC);
    }

    @Test
    void waWhenOutputMismatch() {
        var report = engine.judge(new JavaLanguage(), AC_CODE,
                List.of(new CaseInput("1 2", "999")));
        assertThat(report.verdict()).isEqualTo(Verdict.WA);
    }

    @Test
    void ceWhenCompileFails() {
        var report = engine.judge(new JavaLanguage(), "public class Main { broken",
                List.of(new CaseInput("1 2", "3")));
        assertThat(report.verdict()).isEqualTo(Verdict.CE);
        assertThat(report.compileError()).isNotBlank();
    }

    @Test
    void emptyCasesNeverAc() {
        var report = engine.judge(new JavaLanguage(), AC_CODE, List.of());

        // 「没有可信用例」不是用户代码的结果，而是平台侧没跑成：走 failureReason，verdict 保持为空
        assertThat(report.verdict()).isNull();
        assertThat(report.failureReason()).isEqualTo(FailureReason.NO_TEST_CASE);
        assertThat(report.cases()).isEmpty();
    }

    @Test
    void tleOnInfiniteLoop() {
        var report = engine.judge(new JavaLanguage(), """
                public class Main {
                    public static void main(String[] args) { while (true) {} }
                }
                """, List.of(new CaseInput("1 2", "3")));
        assertThat(report.verdict()).isEqualTo(Verdict.TLE);
    }

    @Test
    void verdictAndFailureReasonAreMutuallyExclusive() {
        var report = engine.judge(new JavaLanguage(), AC_CODE, List.of(new CaseInput("1 2", "3")));
        assertThat(report.verdict()).isEqualTo(Verdict.AC);
        assertThat(report.failureReason()).isNull();

        var failure = engine.judge(new JavaLanguage(), AC_CODE, List.of());
        assertThat(failure.verdict()).isNull();
        assertThat(failure.failureReason()).isNotNull();
    }

    @Test
    void outputOverflowIsOleNotMle() {
        // 输出约 22MB，超过 10MB 上限；此前一律报 MLE（「内存超限」），与实际原因不符
        var report = engine.judge(new JavaLanguage(), """
                public class Main {
                    public static void main(String[] args) {
                        StringBuilder sb = new StringBuilder();
                        for (int i = 0; i < 600_000; i++) {
                            sb.append("0123456789abcdefghijklmnopqrstuvwxyz\\n");
                        }
                        System.out.print(sb);
                    }
                }
                """, List.of(new CaseInput("", "tiny")));

        assertThat(report.verdict()).isEqualTo(Verdict.OLE);
    }

    @Test
    void javaScriptAcWhenAllCasesMatch() {
        var code = """
                const fs = require('fs');
                const data = fs.readFileSync(0, 'utf8').trim().split(/\s+/);
                console.log(Number(data[0]) + Number(data[1]));
                """;
        var report = engine.judge(new com.codedojo.judge.language.JavaScriptLanguage(), code,
                List.of(new CaseInput("1 2", "3"), new CaseInput("10 20", "30")));
        assertThat(report.verdict()).isEqualTo(Verdict.AC);
    }

    @Test
    void infrastructureFailureIsNotMisreportedAsRuntimeError() {
        JudgeExecutor unavailable = request -> ExecutionResult.infrastructureFailure(
                com.codedojo.judge.model.ExecutionFailureReason.PROCESS_START_FAILED,
                "runtime unavailable");
        JudgeEngine unavailableEngine = new JudgeEngine(unavailable, workDir.toString(), new SimpleMeterRegistry(),
                JudgeEngine.BASELINE_COMPILE_TIMEOUT_MS, JudgeEngine.BASELINE_CASE_TIMEOUT_MS,
                JudgeEngine.BASELINE_RUN_TIMEOUT_MS, JudgeEngine.BASELINE_OUTPUT_BYTES);

        assertThatThrownBy(() -> unavailableEngine.judge(new JavaLanguage(), AC_CODE,
                List.of(new CaseInput("1 2", "3"))))
                .isInstanceOf(JudgeInfrastructureException.class);
    }

    /**
     * 判题的超时与输出上限一度是散在四处的字面量：既没法按环境收紧，也没法验证。
     * 注入之后必须守住沙箱红线——**只准比基线更紧**。配得更松就拒绝启动，
     * 而不是等某次误把限制放宽之后，在事故现场才发现。
     */
    @Test
    void refusesAnyLimitLooserThanTheBaseline() {
        assertThatThrownBy(() -> newEngine(JudgeEngine.BASELINE_COMPILE_TIMEOUT_MS + 1,
                JudgeEngine.BASELINE_CASE_TIMEOUT_MS, JudgeEngine.BASELINE_RUN_TIMEOUT_MS,
                JudgeEngine.BASELINE_OUTPUT_BYTES))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("judge.compile-timeout-ms");

        assertThatThrownBy(() -> newEngine(JudgeEngine.BASELINE_COMPILE_TIMEOUT_MS,
                JudgeEngine.BASELINE_CASE_TIMEOUT_MS + 1, JudgeEngine.BASELINE_RUN_TIMEOUT_MS,
                JudgeEngine.BASELINE_OUTPUT_BYTES))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("judge.case-timeout-ms");

        assertThatThrownBy(() -> newEngine(JudgeEngine.BASELINE_COMPILE_TIMEOUT_MS,
                JudgeEngine.BASELINE_CASE_TIMEOUT_MS, JudgeEngine.BASELINE_RUN_TIMEOUT_MS + 1,
                JudgeEngine.BASELINE_OUTPUT_BYTES))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("judge.run-timeout-ms");

        assertThatThrownBy(() -> newEngine(JudgeEngine.BASELINE_COMPILE_TIMEOUT_MS,
                JudgeEngine.BASELINE_CASE_TIMEOUT_MS, JudgeEngine.BASELINE_RUN_TIMEOUT_MS,
                JudgeEngine.BASELINE_OUTPUT_BYTES + 1))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("judge.output-bytes");
    }

    /** 收紧是允许的方向，必须照常接受。 */
    @Test
    void acceptsTighterLimits() {
        newEngine(5000, 1000, 2000, 1024 * 1024);
    }

    private JudgeEngine newEngine(long compileMs, long caseMs, long runMs, long outputBytes) {
        return new JudgeEngine(new ProcessExecutor(), workDir.toString(), new SimpleMeterRegistry(),
                compileMs, caseMs, runMs, outputBytes);
    }
}
