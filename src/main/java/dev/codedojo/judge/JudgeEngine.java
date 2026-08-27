package dev.codedojo.judge;

import dev.codedojo.model.dto.CaseResult;
import dev.codedojo.model.enums.Verdict;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Component
public class JudgeEngine {
    private final JudgeExecutor executor;
    private final String workRoot;

    public JudgeEngine(JudgeExecutor executor,
                       @Value("${judge.work-dir:${java.io.tmpdir}/codedojo}") String workRoot) {
        this.executor = executor;
        this.workRoot = workRoot;
    }

    public JudgeReport judge(Language lang, String code, List<CaseInput> cases) {
        String dir = workRoot + "/" + UUID.randomUUID();
        try {
            Path d = Files.createDirectories(Path.of(dir));
            Files.writeString(d.resolve(lang.sourceFileName()), code);

            ExecutionResult compile = executor.execute(new ExecutionRequest(
                    dir, lang.compileCommand(lang.sourceFileName()), "", 10000, 1024 * 1024));
            if (compile.exitCode() != 0) {
                return new JudgeReport(Verdict.CE, List.of(), compile.stderr());
            }

            List<CaseResult> results = new ArrayList<>();
            for (CaseInput c : cases) {
                long t0 = System.currentTimeMillis();
                ExecutionResult r = executor.execute(new ExecutionRequest(
                        dir, lang.runCommand("Main"), c.input(), 2000, 10 * 1024 * 1024));
                long ms = System.currentTimeMillis() - t0;
                Verdict v = classify(r, c.expected());
                results.add(new CaseResult(v, r.stdout(), ms));
                if (v != Verdict.AC) {
                    return new JudgeReport(v, results, null);
                }
            }
            return new JudgeReport(Verdict.AC, results, null);
        } catch (IOException e) {
            return new JudgeReport(Verdict.SYSTEM_ERROR, List.of(), e.getMessage());
        }
    }

    private Verdict classify(ExecutionResult r, String expected) {
        if (r.timedOut()) {
            return Verdict.TLE;
        }
        if (r.outputTruncated()) {
            return Verdict.MLE;
        }
        if (r.exitCode() != 0) {
            return Verdict.RE;
        }
        String actual = OutputNormalizer.normalize(r.stdout());
        String exp = OutputNormalizer.normalize(expected);
        if (exp.equals(actual)) {
            return Verdict.AC;
        }
        if (isDoublePair(exp, actual) && OutputNormalizer.doublesMatch(exp, actual)) {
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

    public record CaseInput(String input, String expected) {
    }

    public record JudgeReport(Verdict verdict, List<CaseResult> cases, String compileError) {
    }
}
