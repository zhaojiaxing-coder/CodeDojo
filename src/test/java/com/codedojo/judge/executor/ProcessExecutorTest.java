package com.codedojo.judge.executor;

import com.codedojo.judge.model.ExecutionRequest;
import com.codedojo.judge.model.ExecutionResult;
import com.codedojo.judge.model.ExecutionFailureReason;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class ProcessExecutorTest {
    @TempDir
    Path workDir;
    private final ProcessExecutor executor = new ProcessExecutor();

    @Test
    void capturesStdoutAndStderr() {
        ExecutionResult result = executor.execute(new ExecutionRequest(
                workDir.toString(),
                new String[]{"sh", "-c", "echo out; echo err >&2"},
                "", 5000, 1024 * 1024));
        assertThat(result.getExitCode()).isZero();
        assertThat(result.getStdout()).startsWith("out");
        assertThat(result.getStderr()).startsWith("err");
    }

    @Test
    void killsOnTimeout() {
        long t0 = System.currentTimeMillis();
        ExecutionResult result = executor.execute(new ExecutionRequest(
                workDir.toString(),
                new String[]{"sh", "-c", "sleep 10"},
                "", 300, 1024 * 1024));
        assertThat(result.isTimedOut()).isTrue();
        assertThat(System.currentTimeMillis() - t0).isLessThan(3000);
    }

    /**
     * 用户程序不读 stdin 时，64KB 输入会写满管道缓冲区；stdin 必须异步写，
     * 否则主线程卡在 write 上、永远走不到 waitFor，超时形同虚设。
     */
    @Test
    void doesNotHangWhenProgramNeverReadsStdin() {
        String largeInput = "x".repeat(64 * 1024);
        long t0 = System.currentTimeMillis();
        ExecutionResult result = executor.execute(new ExecutionRequest(
                workDir.toString(),
                new String[]{"sh", "-c", "sleep 10"},
                largeInput, 300, 1024 * 1024));
        assertThat(result.isTimedOut()).isTrue();
        assertThat(System.currentTimeMillis() - t0)
                .as("超时判定不能被 stdin 写入阻塞")
                .isLessThan(3000);
    }

    @Test
    void feedsStdin() {
        ExecutionResult result = executor.execute(new ExecutionRequest(
                workDir.toString(),
                new String[]{"sh", "-c", "read x; echo got:$x"},
                "hi", 5000, 1024 * 1024));
        assertThat(result.getStdout()).contains("got:hi");
    }

    @Test
    void reportsProcessStartFailureSeparatelyFromUserRuntimeError() {
        ExecutionResult result = executor.execute(new ExecutionRequest(
                workDir.toString(), new String[]{"command-that-does-not-exist"}, "", 5000, 1024));

        assertThat(result.isInfrastructureFailure()).isTrue();
        assertThat(result.getFailureReason()).isEqualTo(ExecutionFailureReason.PROCESS_START_FAILED);
        assertThat(result.getExitCode()).isEqualTo(-1);
    }

    /**
     * 判题子进程执行的是用户提交的任意代码，绝不能继承判题 JVM 的环境——
     * 那里头有数据库口令和 JWT 密钥，`env` 一条就全泄露了。
     * 刻意保留的两条：PATH（找不到工具链所有语言都会退化成启动失败）与
     * HOME（`go build` 没有 HOME/GOCACHE 会拒绝编译），且 HOME 必须落在本次的沙箱目录里。
     */
    @Test
    void childProcessInheritsNoHostEnvironmentButKeepsPathAndSandboxHome() {
        ExecutionResult result = executor.execute(new ExecutionRequest(
                workDir.toString(),
                new String[]{"sh", "-c", "printf 'HOME=[%s]\\nUSER=[%s]\\nLOGNAME=[%s]\\n"
                        + "JAVA_HOME=[%s]\\nGOCACHE=[%s]\\nDBPW=[%s]\\nJWT=[%s]\\nPATHLEN=%d\\n' "
                        + "\"$HOME\" \"$USER\" \"$LOGNAME\" \"$JAVA_HOME\" \"$GOCACHE\" "
                        + "\"$CODEDOJO_DB_PASSWORD\" \"$JWT_SECRET\" \"${#PATH}\""},
                "", 5000, 1024 * 1024));

        assertThat(result.getExitCode()).isZero();
        assertThat(result.getStdout())
                .as("用户代码不应看到宿主环境与任何凭据")
                .contains("USER=[]")
                .contains("LOGNAME=[]")
                .contains("JAVA_HOME=[]")
                .contains("GOCACHE=[]")
                .contains("DBPW=[]")
                .contains("JWT=[]");
        assertThat(result.getStdout())
                .as("HOME 必须指向本次判题目录，不能是宿主家目录")
                .contains("HOME=[" + workDir + "]")
                .doesNotContain(System.getProperty("user.home"));
        assertThat(result.getStdout())
                .as("PATH 必须留着，否则所有语言都找不到解释器/编译器")
                .doesNotContain("PATHLEN=0");
    }

    /**
     * 用户代码 fork 出继承 stdout 的后台进程、自身正常退出：这是**用户**的正常行为，
     * 不是平台故障。后台进程不关管道就取不到输出，早先会被误判成 PROCESS_IO_FAILED
     * 触发整轮重投，一份 AC 代码因此变成基础设施错误。
     */
    @Test
    void normalExitIsNotBrokenByBackgroundProcessHoldingThePipe() {
        ExecutionResult result = executor.execute(new ExecutionRequest(
                workDir.toString(),
                new String[]{"sh", "-c", "sleep 8 & echo done"},
                "", 5000, 1024 * 1024));

        assertThat(result.isInfrastructureFailure())
                .as("后台进程占住管道不能被当成基础设施故障：%s", result.getStderr())
                .isFalse();
        assertThat(result.getExitCode()).isZero();
        assertThat(result.getStdout().trim()).isEqualTo("done");
    }

    /**
     * Go 判题以前实际上靠「继承了宿主 HOME」才能跑：环境清空后 `go build` 会因为
     * 找不到编译缓存而直接拒绝编译（GOCACHE 与 HOME 都没定义）。Go 这条路径在仓库里
     * 原本没有任何自动化覆盖，所以这个回归会静默发生 —— 这里钉住「沙箱环境本身就够编译」。
     */
    @Test
    void compilesAndRunsGoWithSandboxEnvironmentOnly() throws Exception {
        assumeTrue(goAvailable(), "本机没有 go 工具链，跳过");
        java.nio.file.Files.writeString(workDir.resolve("main.go"),
                "package main\nimport \"fmt\"\nfunc main(){fmt.Println(\"hi\")}\n");

        ExecutionResult build = executor.execute(new ExecutionRequest(
                workDir.toString(), new String[]{"go", "build", "-o", "main", "main.go"},
                "", 120000, 1024 * 1024));
        assertThat(build.getExitCode())
                .as("沙箱环境必须能编译 Go，否则 Go 用户全部变成编译失败：%s", build.getStderr())
                .isZero();

        ExecutionResult run = executor.execute(new ExecutionRequest(
                workDir.toString(), new String[]{"./main"}, "", 10000, 1024 * 1024));
        assertThat(run.getStdout().trim()).isEqualTo("hi");
    }

    /**
     * 资源上限必须真的落在子进程上（用户代码继承的就是它）：
     * -t 是 CPU 秒（POSIX 单位统一），-f 是文件块（单位随 sh 不同，所以这里只断言回读值等于
     * 我们设的值，不去假设 512/1024 哪个）。
     */
    @Test
    void childInheritsCpuAndFileSizeLimits() {
        ExecutionResult result = executor.execute(new ExecutionRequest(
                workDir.toString(), new String[]{"/bin/sh", "-c", "ulimit -t; ulimit -f"},
                "", 5000, 1024 * 1024));

        assertThat(result.getExitCode()).as(result.getStderr()).isZero();
        String[] limits = result.getStdout().trim().split("\\s+");
        assertThat(limits[0]).as("CPU 秒 = ceil(5000/1000)+5").isEqualTo("10");
        assertThat(limits[1]).as("文件块 = MAX_SINGLE_FILE_BYTES/1024")
                .isEqualTo(String.valueOf(ProcessExecutor.MAX_SINGLE_FILE_BYTES / 1024));
    }

    /**
     * 上限不是摆设：单个文件写到超过上限时会被 SIGXFSZ 杀掉。
     * 断言「实际写出的字节数远小于尝试写入的量」，这样无论 sh 把 -f 当 512 还是 1024 字节块都成立。
     *
     * <p>注意它证明的只是**单文件**：RLIMIT_FSIZE 不限制文件个数，写成多个小文件的总量不受此约束。
     * 方法名以前叫 {@code fileSizeLimitStopsAProgramFromFillingTheDisk}，那个名字把
     * 「一个大文件被截断」说成了「写不满磁盘」，是这条测试最容易骗过读者的一处。
     */
    @Test
    void singleFileAboveLimitIsKilledBySigxfsz() {
        long attempt = ProcessExecutor.MAX_SINGLE_FILE_BYTES * 2;
        ExecutionResult result = executor.execute(new ExecutionRequest(
                workDir.toString(),
                new String[]{"/bin/sh", "-c", "head -c " + attempt + " /dev/zero > big"},
                "", 20000, 1024 * 1024));

        assertThat(result.getExitCode()).as("超限即被杀（非 0 退出）").isNotZero();
        java.io.File written = new java.io.File(workDir.toFile(), "big");
        assertThat(written).exists();
        assertThat(written.length())
                .as("尝试写 %d 字节，实际必须被截在更小处", attempt)
                .isLessThan(attempt);
    }

    /**
     * 聚合上限必须真的封住「很多个小文件」——这正是 RLIMIT_FSIZE 管不到的那一类。
     * 三个 1 MiB 文件每个都远低于单文件上限，但总量越过 2 MiB 的聚合上限。
     *
     * <p>断言 `!isTimedOut()` 是关键：看门狗杀进程后 {@code waitFor} 会正常返回（进程已死），
     * 如果实现里把它当超时，用户会拿到 TLE 而不是 DLE，且这条断言会红。
     */
    @Test
    void killsProgramWhoseWorkDirGrowsPastTheAggregateLimit() {
        ProcessExecutor small = new ProcessExecutor(2L * 1024 * 1024);
        try {
            long t0 = System.currentTimeMillis();
            ExecutionResult result = small.execute(new ExecutionRequest(
                    workDir.toString(),
                    new String[]{"/bin/sh", "-c",
                            "head -c 1048576 /dev/zero > a; head -c 1048576 /dev/zero > b; "
                                    + "head -c 1048576 /dev/zero > c; sleep 30"},
                    "", 30000, 1024 * 1024));
            long elapsed = System.currentTimeMillis() - t0;

            assertThat(result.isDiskLimitExceeded()).isTrue();
            assertThat(result.isTimedOut())
                    .as("被看门狗杀掉不是超时：两者在库里是不同的判定")
                    .isFalse();
            assertThat(result.isInfrastructureFailure())
                    .as("写爆磁盘的是用户代码，不是平台故障（平台故障会触发整轮重投）")
                    .isFalse();
            assertThat(result.getExitCode()).isNotZero();
            assertThat(result.getStderr()).contains("超过上限");
            assertThat(elapsed)
                    .as("看门狗最迟应在几百毫秒内发现，绝不能等满 30 秒超时")
                    .isLessThan(8000);
        } finally {
            small.shutdown();
        }
    }

    /**
     * 字节上限拦不住空文件洪水：`> f$i` 写出的字节是 0，但每个条目都吃 inode，
     * 并让判题结束后的整目录删除变慢。条目数上限是这条路径的唯一约束。
     */
    @Test
    void killsProgramThatExplodesTheEntryCount() {
        ProcessExecutor small = new ProcessExecutor(ProcessExecutor.MAX_WORK_DIR_BYTES, 100);
        try {
            ExecutionResult result = small.execute(new ExecutionRequest(
                    workDir.toString(),
                    new String[]{"/bin/sh", "-c",
                            "i=0; while [ $i -lt 300 ]; do : > f$i; i=$((i+1)); done; sleep 30"},
                    "", 30000, 1024 * 1024));

            assertThat(result.isDiskLimitExceeded()).isTrue();
            assertThat(result.isTimedOut()).isFalse();
            assertThat(result.getStderr()).contains("文件数");
        } finally {
            small.shutdown();
        }
    }

    /**
     * 看门狗不能误伤正常判题：这是它最危险的失效方向——杀错一次就是一份 AC 变成 DLE。
     * 默认上限下写 1 MiB 再正常退出，必须一个字都不改地返回。
     */
    @Test
    void programWellUnderTheLimitIsUnaffected() {
        ExecutionResult result = executor.execute(new ExecutionRequest(
                workDir.toString(),
                new String[]{"/bin/sh", "-c", "head -c 1048576 /dev/zero > a; echo ok"},
                "", 10000, 1024 * 1024));

        assertThat(result.isDiskLimitExceeded()).isFalse();
        assertThat(result.getExitCode()).isZero();
        assertThat(result.getStdout().trim()).isEqualTo("ok");
    }

    private boolean goAvailable() {
        try {
            return new ProcessBuilder("go", "version").start().waitFor(10, TimeUnit.SECONDS);
        } catch (IOException | InterruptedException e) {
            if (e instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            return false;
        }
    }

    /**
     * BUG-011：一段不换行的超大输出必须在达到上限时立即截断。
     * 按行读取（readLine）会把整行先读进内存，既撑大堆，又在截断时丢掉全部内容。
     */
    @Test
    void truncatesSingleHugeLineWithoutNewline() {
        long max = 1024 * 1024;
        ExecutionResult result = executor.execute(new ExecutionRequest(
                workDir.toString(),
                new String[]{"sh", "-c", "head -c 4000000 /dev/zero | tr '\\0' 'a'"},
                "", 10000, max));

        assertThat(result.isOutputTruncated()).isTrue();
        assertThat(result.getStdout().length()).isGreaterThan((int) max - 4);
        assertThat(result.getStdout().length()).isLessThanOrEqualTo((int) max);
    }
}
