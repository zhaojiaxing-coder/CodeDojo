package com.codedojo.judge.executor;

import com.codedojo.judge.model.ExecutionRequest;
import com.codedojo.judge.model.ExecutionFailureReason;
import com.codedojo.judge.model.ExecutionResult;
import jakarta.annotation.PreDestroy;
import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

@Component
public class ProcessExecutor implements JudgeExecutor {

    /**
     * 单个文件的大小上限（RLIMIT_FSIZE，靠 {@code ulimit -f} 落地）。
     *
     * <p>取 64 MiB：javac 的 class 文件、go build 的产物都在几 MB 量级，留足余量。
     * 它刻意**不**跟着 `judge.output-bytes` 缩放——那个管的是回传输出截断，两者不是一件事，
     * 跟着它缩放会在有人收紧输出上限时误伤 Go 编译。
     *
     * <p><b>它不是「单次判题写出的总字节数」。</b>RLIMIT_FSIZE 限制的是每一个文件，不限制
     * 文件个数，所以 {@code for i in $(seq 200); do dd ... of=f$i; done} 这种写法能写出
     * 远超此值的总量（实测：{@code ulimit -f 8} 下连续写 5 个 4 KiB 文件全部成功，共 20 KiB，
     * 而单个 16 KiB 文件会被 SIGXFSZ 杀掉）。聚合上限不在这里做，见类注释「已知空缺」。
     */
    static final long MAX_SINGLE_FILE_BYTES = 64L * 1024 * 1024;

    /**
     * stdout/stderr 读取是阻塞 I/O，不能占用 JVM 公共 ForkJoinPool。
     * 2 个 worker 每次最多占 2 个 drain 线程，另留余量给同步“运行”请求。
     */
    private final ExecutorService drainExecutor = new ThreadPoolExecutor(
            8,
            8,
            0L,
            TimeUnit.MILLISECONDS,
            new ArrayBlockingQueue<>(64),
            runnable -> {
                Thread thread = new Thread(runnable, "judge-output-drain");
                thread.setDaemon(true);
                return thread;
            },
            new ThreadPoolExecutor.CallerRunsPolicy());

    @Override
    public ExecutionResult execute(ExecutionRequest request) {
        Process process = null;
        try {
            String path = System.getenv("PATH");
            path = path == null ? "/usr/bin:/bin" : path;

            // 命令不可执行要按「启动失败」如实回，不能扔给 sh：包上 ulimit 之后，
            // 找不到可执行文件的进程会以 127 退出，那个退出码是**用户程序**的语义空间
            // （用户程序自己 exit 127 是合法的），混在一起会把平台故障判成用户的 RE。
            File workDir = Path.of(request.getWorkDir()).toFile();
            String unresolvable = unresolvableCommand(request.getCommand(), workDir, path);
            if (unresolvable != null) {
                return ExecutionResult.infrastructureFailure(ExecutionFailureReason.PROCESS_START_FAILED,
                        "命令不存在或不可执行：" + unresolvable);
            }

            ProcessBuilder processBuilder = new ProcessBuilder(limitedCommand(request.getCommand(), request.getTimeoutMs()));
            processBuilder.directory(workDir);
            // 这里跑的是用户提交的任意代码：环境必须清空，否则 `env` 一条就把数据库口令和
            // JWT 密钥交出去了。只留两条，且都是刻意选的：
            //   PATH —— javac/java/python3/node/go 全靠它定位，去掉就等于所有语言退化成
            //            PROCESS_START_FAILED；
            //   HOME —— 指向本次判题的工作目录。工具链需要一个可写的 HOME（`go build` 在
            //            HOME 与 GOCACHE 都没有时直接拒绝编译），指到 workDir 之后编译缓存
            //            不再跨提交共享，也写不进宿主真实家目录。
            processBuilder.environment().clear();
            processBuilder.environment().put("PATH", path);
            processBuilder.environment().put("HOME", request.getWorkDir());
            process = processBuilder.start();

            try (var stdin = process.getOutputStream()) {
                stdin.write((request.getStdin() == null ? "" : request.getStdin()).getBytes(StandardCharsets.UTF_8));
            }

            var stdoutFuture = drain(process.getInputStream(), request.getMaxOutputBytes());
            var stderrFuture = drain(process.getErrorStream(), request.getMaxOutputBytes());

            boolean timedOut = !process.waitFor(request.getTimeoutMs(), TimeUnit.MILLISECONDS);
            // 无条件回收后代，不能只在超时时做：用户代码 `sleep 8 & echo done` 这种
            // fork 后自身正常退出是常见写法，后台进程还攥着管道写端，read() 就永远不返回，
            // 于是用户的 AC 被判成 PROCESS_IO_FAILED 走平台重投。
            destroy(process);

            Drain stdout = stdoutFuture.get(2, TimeUnit.SECONDS);
            Drain stderr = stderrFuture.get(2, TimeUnit.SECONDS);
            if (stdout.error() != null || stderr.error() != null) {
                return ExecutionResult.infrastructureFailure(ExecutionFailureReason.PROCESS_IO_FAILED,
                        firstNonBlank(stdout.error(), stderr.error()));
            }
            return new ExecutionResult(timedOut ? -1 : process.exitValue(), timedOut,
                    stdout.text(), stderr.text(), stdout.truncated() || stderr.truncated());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            destroy(process);
            return ExecutionResult.infrastructureFailure(ExecutionFailureReason.PROCESS_WAIT_FAILED,
                    messageOf(e));
        } catch (IOException e) {
            destroy(process);
            ExecutionFailureReason reason = process == null
                    ? ExecutionFailureReason.PROCESS_START_FAILED
                    : ExecutionFailureReason.PROCESS_IO_FAILED;
            return ExecutionResult.infrastructureFailure(reason, messageOf(e));
        } catch (ExecutionException | TimeoutException | RuntimeException e) {
            destroy(process);
            return ExecutionResult.infrastructureFailure(ExecutionFailureReason.PROCESS_IO_FAILED,
                    messageOf(e));
        }
    }

    private void destroy(Process process) {
        if (process == null) {
            return;
        }
        process.descendants().forEach(ProcessHandle::destroyForcibly);
        process.destroyForcibly();
    }

    /**
     * 用 {@code sh} 包一层 ulimit 再 {@code exec}：
     *
     * <ul>
     *   <li>{@code -t}（CPU 秒）取 {@code ceil(timeoutMs/1000)+5}：**只当兜底**。正常的 TLE 由
     *       墙钟超时判出，留这 5 秒余量是为了不让 CPU 上限抢在墙钟前面把 TLE 变成 RE
     *       （判题机负载高时，用户代码可能只跑了几秒墙钟却烧掉更多 CPU）。</li>
     *   <li>{@code -f}（文件块）限**单个**文件，超限即 SIGXFSZ；文件个数与总字节数不受它约束。
     *       单位在不同 sh 上不一样（POSIX 说 512 字节块，bash 实际按 1024），所以按 1024 折算——
     *       宁可紧一档（512 单位的 shell 上只有 32 MiB），也不让上限在另一个 shell 上翻倍。</li>
     * </ul>
     *
     * <p>已知空缺：判题目录的**总**占用没有运行时上限。提交代码在墙钟超时内能写多少就写多少，
     * 结束后由 {@code JudgeEngine} 整个目录删掉，所以是「瞬时磁盘压力」而不是永久泄漏。
     * 要真正封住，得把工作目录挂到有容量限制的 tmpfs / 卷上，或在执行期间加占用看门狗；
     * 那是部署与实现的选择，不用一句注释假装已经有了。</p>
     *
     * <p>不加 {@code -u}（NPROC 按 uid 计数，判题服务与用户代码同 uid，会先把服务自己的
     * fork 限死）、不加 {@code -v}/RLIMIT_AS（macOS 上 libmalloc 不尊重，加了是假安全感）。
     *
     * <p>{@code exec "$@"} 保留原始 argv，命令与参数不经过 shell 二次解析。
     */
    private String[] limitedCommand(String[] command, long timeoutMs) {
        long cpuSeconds = (Math.max(timeoutMs, 0) + 999) / 1000 + 5;
        long fileBlocks = MAX_SINGLE_FILE_BYTES / 1024;
        String script = "ulimit -t " + cpuSeconds + "; ulimit -f " + fileBlocks + "; exec \"$@\"";
        String[] wrapped = new String[command.length + 4];
        wrapped[0] = "/bin/sh";
        wrapped[1] = "-c";
        wrapped[2] = script;
        wrapped[3] = "codedojo-judge"; // $0，仅用于 sh 的报错前缀
        System.arraycopy(command, 0, wrapped, 4, command.length);
        return wrapped;
    }

    /**
     * 命令的首段（可执行文件）能否被找到并执行；不能则返回它，能则返回 {@code null}。
     * 含 {@code /} 的按工作目录（相对）或绝对路径解析，否则在该子进程将拿到的 PATH 里找。
     */
    private String unresolvableCommand(String[] command, File workDir, String path) {
        String binary = command.length == 0 ? null : command[0];
        if (binary == null || binary.isBlank()) {
            // 空命令：也按启动失败回，别把 NPE 漏给 processBuilder.start()
            return "";
        }
        if (binary.indexOf('/') >= 0) {
            File file = new File(binary);
            if (!file.isAbsolute()) {
                file = new File(workDir, binary);
            }
            return isRunnable(file) ? null : binary;
        }
        for (String directory : path.split(File.pathSeparator)) {
            if (!directory.isBlank() && isRunnable(new File(directory, binary))) {
                return null;
            }
        }
        return binary;
    }

    private boolean isRunnable(File file) {
        return file.canExecute() && !file.isDirectory();
    }

    private String firstNonBlank(String first, String second) {
        return first != null && !first.isBlank() ? first : second;
    }

    private String messageOf(Exception e) {
        return e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
    }

    /**
     * 按字节流读取并在达到上限时立即停止：不能按行读，
     * 否则一段不换行的超大输出会先把整行读进内存（撑爆判题 JVM），截断时还会丢掉全部内容。
     */
    private CompletableFuture<Drain> drain(InputStream inputStream, long max) {
        return CompletableFuture.supplyAsync(() -> {
            ByteArrayOutputStream buffer = new ByteArrayOutputStream();
            boolean truncated = false;
            try (inputStream) {
                byte[] chunk = new byte[8192];
                int n;
                while ((n = inputStream.read(chunk)) != -1) {
                    long remaining = max - buffer.size();
                    if (remaining <= 0) {
                        truncated = true;
                        break;
                    }
                    int keep = (int) Math.min(n, remaining);
                    buffer.write(chunk, 0, keep);
                    if (keep < n) {
                        truncated = true;
                        break;
                    }
                }
            } catch (IOException e) {
                return new Drain(buffer.toString(StandardCharsets.UTF_8), truncated, e.getMessage());
            }
            return new Drain(buffer.toString(StandardCharsets.UTF_8), truncated, null);
        }, drainExecutor);
    }

    @PreDestroy
    void shutdown() {
        drainExecutor.shutdownNow();
    }

    private record Drain(String text, boolean truncated, String error) {
    }
}
