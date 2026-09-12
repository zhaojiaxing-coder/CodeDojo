package com.codedojo.judge.executor;

import com.codedojo.judge.model.ExecutionRequest;
import com.codedojo.judge.model.ExecutionResult;
import com.codedojo.judge.model.ExecutionFailureReason;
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
        assertThat(r.getExitCode()).isZero();
        assertThat(r.getStdout()).startsWith("out");
        assertThat(r.getStderr()).startsWith("err");
    }

    @Test
    void killsOnTimeout() {
        long t0 = System.currentTimeMillis();
        ExecutionResult r = executor.execute(new ExecutionRequest(
                dir.toString(),
                new String[]{"sh", "-c", "sleep 10"},
                "", 300, 1024 * 1024));
        assertThat(r.isTimedOut()).isTrue();
        assertThat(System.currentTimeMillis() - t0).isLessThan(3000);
    }

    @Test
    void feedsStdin() {
        ExecutionResult r = executor.execute(new ExecutionRequest(
                dir.toString(),
                new String[]{"sh", "-c", "read x; echo got:$x"},
                "hi", 5000, 1024 * 1024));
        assertThat(r.getStdout()).contains("got:hi");
    }

    @Test
    void reportsProcessStartFailureSeparatelyFromUserRuntimeError() {
        ExecutionResult r = executor.execute(new ExecutionRequest(
                dir.toString(), new String[]{"command-that-does-not-exist"}, "", 5000, 1024));

        assertThat(r.isInfrastructureFailure()).isTrue();
        assertThat(r.getFailureReason()).isEqualTo(ExecutionFailureReason.PROCESS_START_FAILED);
        assertThat(r.getExitCode()).isEqualTo(-1);
    }

    /**
     * BUG-011：一段不换行的超大输出必须在达到上限时立即截断。
     * 按行读取（readLine）会把整行先读进内存，既撑大堆，又在截断时丢掉全部内容。
     */
    @Test
    void truncatesSingleHugeLineWithoutNewline() {
        long max = 1024 * 1024;
        ExecutionResult r = executor.execute(new ExecutionRequest(
                dir.toString(),
                new String[]{"sh", "-c", "head -c 4000000 /dev/zero | tr '\\0' 'a'"},
                "", 10000, max));

        assertThat(r.isOutputTruncated()).isTrue();
        assertThat(r.getStdout().length()).isGreaterThan((int) max - 4);
        assertThat(r.getStdout().length()).isLessThanOrEqualTo((int) max);
    }
}
