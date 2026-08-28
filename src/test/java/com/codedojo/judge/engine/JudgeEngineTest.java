package com.codedojo.judge.engine;

import com.codedojo.judge.executor.ProcessExecutor;
import com.codedojo.judge.language.JavaLanguage;
import com.codedojo.judge.model.CaseInput;
import com.codedojo.model.enums.Verdict;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class JudgeEngineTest {
    @TempDir
    Path dir;
    private JudgeEngine engine;

    @BeforeEach
    void setUp() {
        engine = new JudgeEngine(new ProcessExecutor(), dir.toString(), new SimpleMeterRegistry());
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
        assertThat(report.getVerdict()).isEqualTo(Verdict.AC);
    }

    @Test
    void waWhenOutputMismatch() {
        var report = engine.judge(new JavaLanguage(), AC_CODE,
                List.of(new CaseInput("1 2", "999")));
        assertThat(report.getVerdict()).isEqualTo(Verdict.WA);
    }

    @Test
    void ceWhenCompileFails() {
        var report = engine.judge(new JavaLanguage(), "public class Main { broken",
                List.of(new CaseInput("1 2", "3")));
        assertThat(report.getVerdict()).isEqualTo(Verdict.CE);
        assertThat(report.getCompileError()).isNotBlank();
    }

    @Test
    void emptyCasesNeverAc() {
        var report = engine.judge(new JavaLanguage(), AC_CODE, List.of());
        assertThat(report.getVerdict()).isEqualTo(Verdict.NO_TEST_CASE);
    }

    @Test
    void tleOnInfiniteLoop() {
        var report = engine.judge(new JavaLanguage(), """
                public class Main {
                    public static void main(String[] args) { while (true) {} }
                }
                """, List.of(new CaseInput("1 2", "3")));
        assertThat(report.getVerdict()).isEqualTo(Verdict.TLE);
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
        assertThat(report.getVerdict()).isEqualTo(Verdict.AC);
    }
}
