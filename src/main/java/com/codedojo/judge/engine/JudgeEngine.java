package com.codedojo.judge.engine;

import com.codedojo.judge.executor.JudgeExecutor;
import com.codedojo.judge.JudgeInfrastructureException;
import com.codedojo.judge.language.Language;
import com.codedojo.judge.model.CaseInput;
import com.codedojo.judge.model.ExecutionRequest;
import com.codedojo.judge.model.ExecutionResult;
import com.codedojo.judge.model.JudgeReport;
import com.codedojo.judge.model.OutputNormalizer;
import com.codedojo.judge.model.RunReport;
import com.codedojo.judge.model.JudgeCaseResult;
import com.codedojo.question.model.enums.FailureReason;
import com.codedojo.question.model.enums.Verdict;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

@Component
public class JudgeEngine {
    /**
     * 基线 = 注入之前这些限制的实际取值。它们存在的唯一作用是当上界：判题执行的是用户
     * 提交的任意代码，沙箱红线是**只准收紧不准放宽**，所以任何比这里更松的配置都在启动时被拒绝。
     */
    public static final long BASELINE_COMPILE_TIMEOUT_MS = 10_000;
    public static final long BASELINE_CASE_TIMEOUT_MS = 2_000;
    public static final long BASELINE_RUN_TIMEOUT_MS = 5_000;
    public static final long BASELINE_OUTPUT_BYTES = 10 * 1024 * 1024;

    /**
     * 编译阶段的输出上限冻结在 1MB，不做成可调项：那里装的是编译器自己的诊断信息，
     * 不是用户可控的数据量，没有按环境放宽的理由。
     */
    private static final long COMPILE_OUTPUT_BYTES = 1024 * 1024;

    private final JudgeExecutor executor;
    private final String workRoot;
    private final MeterRegistry meterRegistry;
    private final long compileTimeoutMs;
    private final long caseTimeoutMs;
    private final long runTimeoutMs;
    private final long outputBytes;

    public JudgeEngine(JudgeExecutor executor,
                       @Value("${judge.work-dir:${java.io.tmpdir}/codedojo}") String workRoot,
                       MeterRegistry meterRegistry,
                       @Value("${judge.compile-timeout-ms:10000}") long compileTimeoutMs,
                       @Value("${judge.case-timeout-ms:2000}") long caseTimeoutMs,
                       @Value("${judge.run-timeout-ms:5000}") long runTimeoutMs,
                       @Value("${judge.output-bytes:10485760}") long outputBytes) {
        this.executor = executor;
        this.workRoot = workRoot;
        this.meterRegistry = meterRegistry;
        this.compileTimeoutMs = requireNoLooser("judge.compile-timeout-ms",
                compileTimeoutMs, BASELINE_COMPILE_TIMEOUT_MS);
        this.caseTimeoutMs = requireNoLooser("judge.case-timeout-ms",
                caseTimeoutMs, BASELINE_CASE_TIMEOUT_MS);
        this.runTimeoutMs = requireNoLooser("judge.run-timeout-ms",
                runTimeoutMs, BASELINE_RUN_TIMEOUT_MS);
        this.outputBytes = requireNoLooser("judge.output-bytes",
                outputBytes, BASELINE_OUTPUT_BYTES);
    }

    private static long requireNoLooser(String key, long configured, long baseline) {
        if (configured <= 0) {
            throw new IllegalStateException(key + " 必须是正数，实际 " + configured);
        }
        if (configured > baseline) {
            throw new IllegalStateException(key + " 比基线更松：" + configured + " > " + baseline
                    + "（判题沙箱的执行限制只准收紧，不准放宽）");
        }
        return configured;
    }

    /**
     * 判题入口：无论走哪条返回路径，都记录耗时（judge.duration）与结果分布（judge.verdict）。
     */
    public JudgeReport judge(Language lang, String code, List<CaseInput> cases) {
        Timer.Sample sample = Timer.start(meterRegistry);
        try {
            JudgeReport report = doJudge(lang, code, cases);
            meterRegistry.counter("judge.verdict", "verdict", report.outcomeLabel()).increment();
            return report;
        } finally {
            sample.stop(Timer.builder("judge.duration").description("judge engine total time").register(meterRegistry));
        }
    }

    private JudgeReport doJudge(Language lang, String code, List<CaseInput> cases) {
        String workDir = workRoot + "/" + UUID.randomUUID();
        try {
            Path workDirPath = Files.createDirectories(Path.of(workDir));
            Files.writeString(workDirPath.resolve(lang.sourceFileName()), code);

            ExecutionResult compile = executor.execute(new ExecutionRequest(
                    workDir, lang.compileCommand(lang.sourceFileName()), "", compileTimeoutMs, COMPILE_OUTPUT_BYTES));
            ensureExecutionSucceeded(compile);
            if (compile.isDiskLimitExceeded()) {
                // 编译子进程同样被看门狗管着（`go build` 的 GOCACHE 落在 HOME=判题目录）。
                // 超限时编译器根本没跑完，报 CE 会把「你写了太多东西」说成「你语法错了」。
                return JudgeReport.graded(Verdict.DLE, List.of(), compile.getStderr());
            }
            if (compile.getExitCode() != 0) {
                return JudgeReport.graded(Verdict.CE, List.of(), compile.getStderr());
            }

            List<JudgeCaseResult> results = new ArrayList<>();
            if (cases == null || cases.isEmpty()) {
                // 空测试集不允许判为 AC：这不是「用户代码的结果」，而是平台侧没跑成，
                // 因此走 failureReason 而不是 verdict（上层本来也会在提交入口拦掉这种题）。
                return JudgeReport.failure(FailureReason.NO_TEST_CASE, "该题没有可信用例，未执行任何代码");
            }
            for (CaseInput caseInput : cases) {
                long t0 = System.currentTimeMillis();
                ExecutionResult result = executor.execute(new ExecutionRequest(
                        workDir, lang.runCommand("Main"), caseInput.getInput(), caseTimeoutMs, outputBytes));
                ensureExecutionSucceeded(result);
                long ms = System.currentTimeMillis() - t0;
                Verdict verdict = classify(result, caseInput.getExpected());
                results.add(new JudgeCaseResult(caseInput.getJudgeCaseId(), verdict, result.getStdout(), ms));
                if (verdict != Verdict.AC) {
                    // DLE 的原因只在 stderr 里（「写入超过上限 512 MiB」）。不把它带上去，
                    // 用户只会看到一个孤零零的「磁盘超限」，不知道是自己的输出文件还是日志。
                    return JudgeReport.graded(verdict, results, verdict == Verdict.DLE ? result.getStderr() : null);
                }
            }
            return JudgeReport.graded(Verdict.AC, results, null);
        } catch (IOException e) {
            throw new JudgeInfrastructureException("判题工作目录不可用", e);
        } finally {
            deleteDir(Path.of(workDir));
        }
    }

    /**
     * 单输入运行：编译 + 跑一次，不做输出比对。
     * 用于「运行」端点与共识自省中从参考解产出期望输出。
     */
    public RunReport run(Language lang, String code, String input) {
        String workDir = workRoot + "/" + UUID.randomUUID();
        try {
            Path workDirPath = Files.createDirectories(Path.of(workDir));
            Files.writeString(workDirPath.resolve(lang.sourceFileName()), code);

            ExecutionResult compile = executor.execute(new ExecutionRequest(
                    workDir, lang.compileCommand(lang.sourceFileName()), "", compileTimeoutMs, COMPILE_OUTPUT_BYTES));
            ensureExecutionSucceeded(compile);
            if (compile.isDiskLimitExceeded()) {
                return RunReport.ran(Verdict.DLE, "", compile.getStderr(), 0);
            }
            if (compile.getExitCode() != 0) {
                return RunReport.ran(Verdict.CE, "", compile.getStderr(), 0);
            }

            long t0 = System.currentTimeMillis();
            ExecutionResult result = executor.execute(new ExecutionRequest(
                    workDir, lang.runCommand("Main"), input, runTimeoutMs, outputBytes));
            ensureExecutionSucceeded(result);
            long ms = System.currentTimeMillis() - t0;
            return RunReport.ran(classifyRun(result), result.getStdout(), result.getStderr(), ms);
        } catch (JudgeInfrastructureException e) {
            return RunReport.failure(FailureReason.SYSTEM_ERROR, e.getMessage());
        } catch (IOException e) {
            return RunReport.failure(FailureReason.SYSTEM_ERROR, e.getMessage());
        } finally {
            deleteDir(Path.of(workDir));
        }
    }

    private void deleteDir(Path directory) {
        if (directory == null || !Files.exists(directory)) {
            return;
        }
        try (var stream = Files.walk(directory)) {
            stream.sorted(Comparator.reverseOrder()).map(Path::toFile).forEach(java.io.File::delete);
        } catch (IOException ignored) {
        }
    }

    private Verdict classifyRun(ExecutionResult result) {
        if (result.isTimedOut()) {
            return Verdict.TLE;
        }
        // 排在 isTimedOut 之后、其余之前：看门狗杀进程会让 waitFor 正常返回（进程已死），
        // 于是 timedOut 为 false、退出码非 0，不先认这一条就会被当成 RE。
        if (result.isDiskLimitExceeded()) {
            return Verdict.DLE;
        }
        if (result.isOutputTruncated()) {
            // 输出超限不是内存超限：此前一律报 MLE，会把用户往错误的方向引导
            return Verdict.OLE;
        }
        if (result.getExitCode() != 0) {
            return Verdict.RE;
        }
        return Verdict.AC;
    }

    private void ensureExecutionSucceeded(ExecutionResult result) {
        if (result.isInfrastructureFailure()) {
            throw new JudgeInfrastructureException("判题进程不可用: " + result.getStderr());
        }
    }

    private Verdict classify(ExecutionResult result, String expected) {
        if (result.isTimedOut()) {
            return Verdict.TLE;
        }
        if (result.isDiskLimitExceeded()) {
            return Verdict.DLE;
        }
        if (result.isOutputTruncated()) {
            return Verdict.OLE;
        }
        if (result.getExitCode() != 0) {
            return Verdict.RE;
        }
        String actual = OutputNormalizer.normalize(result.getStdout());
        String expectedNormalized = OutputNormalizer.normalize(expected);
        if (expectedNormalized.equals(actual)) {
            return Verdict.AC;
        }
        if (isDoublePair(expectedNormalized, actual) && OutputNormalizer.doublesMatch(expectedNormalized, actual)) {
            return Verdict.AC;
        }
        return Verdict.WA;
    }

    private boolean isDoublePair(String a, String b) {
        try {
            Double.parseDouble(a.trim());
            Double.parseDouble(b.trim());
            return true;
        } catch (NumberFormatException e) {
            return false;
        }
    }
}
