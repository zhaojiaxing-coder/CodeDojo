package dev.codedojo.judge;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class ProcessExecutorTest {
    @TempDir
    Path dir;
    private final ProcessExecutor executor = new ProcessExecutor();

    @Test
    void capturesStdoutAndStderr() {
        ExecutionResult r = executor.execute(new ExecutionRequest(
                dir.toString(),
                new String[]{"sh", "-c", "echo out; echo err >&2"},
                "", 5000, 1024 * 1024));
        assertThat(r.exitCode()).isZero();
        assertThat(r.stdout()).startsWith("out");
        assertThat(r.stderr()).startsWith("err");
    }

    @Test
    void killsOnTimeout() {
        long t0 = System.currentTimeMillis();
        ExecutionResult r = executor.execute(new ExecutionRequest(
                dir.toString(),
                new String[]{"sh", "-c", "sleep 10"},
                "", 300, 1024 * 1024));
        assertThat(r.timedOut()).isTrue();
        assertThat(System.currentTimeMillis() - t0).isLessThan(3000);
    }

    @Test
    void feedsStdin() {
        ExecutionResult r = executor.execute(new ExecutionRequest(
                dir.toString(),
                new String[]{"sh", "-c", "read x; echo got:$x"},
                "hi", 5000, 1024 * 1024));
        assertThat(r.stdout()).contains("got:hi");
    }
}
