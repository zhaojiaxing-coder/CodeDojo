package com.codedojo.judge.executor;

import com.codedojo.judge.model.ExecutionRequest;
import com.codedojo.judge.model.ExecutionFailureReason;
import com.codedojo.judge.model.ExecutionResult;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicReference;

@Slf4j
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
     * 而单个 16 KiB 文件会被 SIGXFSZ 杀掉）。聚合上限不在这里做，见 {@link #MAX_WORK_DIR_BYTES}
     * 与 {@link #inspectWorkDir}。
     */
    static final long MAX_SINGLE_FILE_BYTES = 64L * 1024 * 1024;

    /**
     * 判题工作目录**总**占用的上限（聚合口径，与 {@link #MAX_SINGLE_FILE_BYTES} 的单文件口径无关）。
     *
     * <p>512 MiB 是实测量级定出来的，不是拍的：`HOME` 指向判题目录，所以 `go build` 的 GOCACHE
     * 也落在这里。实测首次构建一个 `import net/http` 的 hello world 占 116 MiB / 1379 个文件
     * （只 import fmt 时是 39 MiB / 411 个），留约 4 倍余量。再小会误杀正常的 Go 编译。
     *
     * <p>它同时是**默认值与硬上限**：配置只能把它调小。放宽意味着单个提交能把判题机的
     * 盘吃掉，与「判题沙箱只准收紧不准放宽」相悖，所以不做成可放大项。
     */
    static final long MAX_WORK_DIR_BYTES = 512L * 1024 * 1024;

    /**
     * 目录条目数上限（文件 + 子目录）。
     *
     * <p>只看字节数拦不住空文件洪水：`for i in $(seq 200000); do : > f$i; done` 写的字节是 0，
     * 却能吃光 inode，并让判题结束后的整目录删除（Files.walk + 逐个 delete）从毫秒级变成秒级。
     * 5 万条对正常判题够用——Go 那次实测是 1379 个文件，留了 36 倍余量。
     */
    static final long MAX_WORK_DIR_ENTRIES = 50_000;

    /**
     * 采样间隔。250 ms 是「发现得够快」与「扫描开销可忽略」的折中：一次正常判题目录只有几百
     * 到几千个条目，单次遍历在毫秒级；间隔再小会让恶意构造的深目录把 CPU 烧在采样本身上。
     */
    static final long WATCHDOG_INTERVAL_MS = 250;

    private final long maxWorkDirBytes;
    private final long maxWorkDirEntries;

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

    /**
     * 看门狗自己的线程：扫描目录树是纯 I/O + 元数据操作，不能挤占 drainExecutor
     * （那 8 个线程正卡在管道 read 上，被占用就等于输出没人读，进程反过来被写端阻塞）。
     * 2 个线程够用：单次采样毫秒级，间隔 250 ms，并发判题数本来就被 worker 池限死。
     */
    private final ScheduledExecutorService watchdogExecutor;

    @Autowired
    public ProcessExecutor(@Value("${judge.work-dir-max-bytes:536870912}") long maxWorkDirBytes) {
        this(maxWorkDirBytes, MAX_WORK_DIR_ENTRIES);
    }

    /** 走生产默认上限；给测试与非 Spring 场景用。 */
    public ProcessExecutor() {
        this(MAX_WORK_DIR_BYTES, MAX_WORK_DIR_ENTRIES);
    }

    ProcessExecutor(long maxWorkDirBytes, long maxWorkDirEntries) {
        this.maxWorkDirBytes = requireWithin("judge.work-dir-max-bytes", maxWorkDirBytes, MAX_WORK_DIR_BYTES);
        this.maxWorkDirEntries = requireWithin("judge.work-dir-max-entries", maxWorkDirEntries, MAX_WORK_DIR_ENTRIES);
        ScheduledThreadPoolExecutor scheduler = new ScheduledThreadPoolExecutor(2, runnable -> {
            Thread thread = new Thread(runnable, "judge-workdir-watchdog");
            thread.setDaemon(true);
            return thread;
        });
        // 每个判题结束都会 cancel 一次采样任务；不清理已取消的任务，队列会随着判题次数无限增长。
        scheduler.setRemoveOnCancelPolicy(true);
        this.watchdogExecutor = scheduler;
    }

    /**
     * 上限只准收紧：放宽会直接变成「单个提交能吃掉多少判题机磁盘」，没有正当理由。
     */
    private static long requireWithin(String key, long value, long ceiling) {
        if (value <= 0 || value > ceiling) {
            throw new IllegalStateException(key + " 必须在 (0, " + ceiling + "] 内，实际 " + value
                    + "（判题沙箱的执行限制只准收紧，不准放宽）");
        }
        return value;
    }

    @Override
    public ExecutionResult execute(ExecutionRequest request) {
        Process process = null;
        ScheduledFuture<?> watchdog = null;
        // 看门狗判定超限后写这里；其他分支只读。用 AtomicReference<String> 而不是 boolean，
        // 是因为「为什么超限」（字节还是条目数）要原样带给用户。
        AtomicReference<String> diskLimit = new AtomicReference<>();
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

            // 看门狗从这一刻开始采样：`go build` 的 GOCACHE 落在 HOME（=判题目录），
            // 编译阶段同样能写爆磁盘，不能只在「运行」阶段管。
            final Process running = process;
            final Path watchedDir = Path.of(request.getWorkDir());
            watchdog = watchdogExecutor.scheduleWithFixedDelay(
                    () -> inspectWorkDir(watchedDir, running, diskLimit),
                    WATCHDOG_INTERVAL_MS, WATCHDOG_INTERVAL_MS, TimeUnit.MILLISECONDS);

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

            // 收尾再采一次。只靠 250 ms 的定时采样会被「快速写爆再退出」整条逃掉：
            // 实测一个 Java 程序 214 ms 就能写完 4 MiB 并退出，那时第一 tick 还没到，
            // 于是超限被静默放过。这一次遍历是同步的，代价是一次目录扫描（正常判题几十到
            // 几千个条目，毫秒级），换来的是「进程退出后目录一定被检查过」。
            inspectWorkDir(watchedDir, process, diskLimit);

            Drain stdout = stdoutFuture.get(2, TimeUnit.SECONDS);
            Drain stderr = stderrFuture.get(2, TimeUnit.SECONDS);

            String notice = diskLimit.get();
            if (notice != null) {
                // 被看门狗 SIGKILL 之后管道会异常关闭，那个 IO 错误是**结果**不是原因：
                // 先于通用错误分支返回，否则一次资源滥用会被当成平台故障重投。
                // 保留 timedOut：既超时又超限时让 TLE 优先（那是更早发生的判定），
                // classify 里的顺序与这里一致。
                return new ExecutionResult(-1, timedOut, stdout.text(), withNotice(notice, stderr.text()),
                        stdout.truncated() || stderr.truncated(), null, true);
            }
            if (stdout.error() != null || stderr.error() != null) {
                return ExecutionResult.infrastructureFailure(ExecutionFailureReason.PROCESS_IO_FAILED,
                        firstNonBlank(stdout.error(), stderr.error()));
            }
            return new ExecutionResult(timedOut ? -1 : process.exitValue(), timedOut,
                    stdout.text(), stderr.text(), stdout.truncated() || stderr.truncated());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            destroy(process);
            return diskLimit.get() != null ? diskLimitFailure(diskLimit.get())
                    : ExecutionResult.infrastructureFailure(ExecutionFailureReason.PROCESS_WAIT_FAILED,
                            messageOf(e));
        } catch (IOException e) {
            destroy(process);
            if (diskLimit.get() != null) {
                return diskLimitFailure(diskLimit.get());
            }
            ExecutionFailureReason reason = process == null
                    ? ExecutionFailureReason.PROCESS_START_FAILED
                    : ExecutionFailureReason.PROCESS_IO_FAILED;
            return ExecutionResult.infrastructureFailure(reason, messageOf(e));
        } catch (ExecutionException | TimeoutException | RuntimeException e) {
            destroy(process);
            return diskLimit.get() != null ? diskLimitFailure(diskLimit.get())
                    : ExecutionResult.infrastructureFailure(ExecutionFailureReason.PROCESS_IO_FAILED,
                            messageOf(e));
        } finally {
            if (watchdog != null) {
                watchdog.cancel(false);
            }
        }
    }

    /**
     * 采样判题目录的总占用，超限就杀掉进程并留下原因。
     *
     * <p>这个方法跑在调度线程上，**绝不能向外抛异常**：{@code scheduleWithFixedDelay} 一旦收到
     * 异常就会永久取消该任务，看门狗会静默失效（而所有测试仍然绿，因为没人断言它还在跑）。
     * 目录正在被删除、某个子目录权限不足，都只是「这一轮看不到」，不是「不再看了」。
     *
     * <p><b>它管不到的一种情况</b>：用户程序 fork 出后台进程后自己退出。主进程一退出判题就结束，
     * 看门狗随 {@code execute} 一起收工，那个后台进程仍能继续往目录里写，直到
     * {@code JudgeEngine} 把整个目录删掉。封住它需要进程组 / cgroup 级别的清理，采样解决不了；
     * 这里如实记下，不用一句「已有看门狗」假装覆盖了。
     */
    private void inspectWorkDir(Path root, Process process, AtomicReference<String> diskLimit) {
        Occupancy occupancy = new Occupancy(maxWorkDirBytes, maxWorkDirEntries);
        try {
            Files.walkFileTree(root, occupancy);
        } catch (IOException | RuntimeException e) {
            log.debug("工作目录采样跳过 {}：{}", root, e.toString());
            return;
        }
        if (!occupancy.byteLimitHit && !occupancy.entryLimitHit) {
            return;
        }
        String detail = occupancy.byteLimitHit
                ? "判题工作目录写入超过上限 " + humanBytes(maxWorkDirBytes)
                : "判题工作目录文件数超过上限 " + maxWorkDirEntries + " 个";
        if (diskLimit.compareAndSet(null, detail + "，执行已终止")) {
            log.warn("{}：{}", detail, root);
        }
        destroy(process);
    }

    private ExecutionResult diskLimitFailure(String notice) {
        return new ExecutionResult(-1, false, "", notice, false, null, true);
    }

    private String withNotice(String notice, String stderr) {
        return stderr == null || stderr.isBlank() ? notice : notice + "\n" + stderr;
    }

    private static String humanBytes(long bytes) {
        if (bytes % (1024L * 1024) == 0) {
            return bytes / (1024L * 1024) + " MiB";
        }
        if (bytes % 1024 == 0) {
            return bytes / 1024 + " KiB";
        }
        return bytes + " B";
    }

    /**
     * 一次目录遍历的累加器，超限即 {@code TERMINATE} —— 不等遍历完才判断。
     *
     * <p>提前终止不是优化，是正确性的一部分：目录里已经有 200 万个条目时，
     * 「先算完再比较」会让每次采样都跑满整个目录树，看门狗自己变成负载源。
     */
    private static final class Occupancy extends SimpleFileVisitor<Path> {
        private final long maxBytes;
        private final long maxEntries;
        private long bytes;
        private long entries;
        private boolean byteLimitHit;
        private boolean entryLimitHit;

        private Occupancy(long maxBytes, long maxEntries) {
            this.maxBytes = maxBytes;
            this.maxEntries = maxEntries;
        }

        @Override
        public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) {
            entries++;
            return next();
        }

        @Override
        public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) {
            // walkFileTree 默认**不跟随**符号链接，attrs 取的是链接自身而不是目标，
            // 所以 `ln -s / f` 不会把宿主的整个根目录算进判题占用。
            bytes += attrs.size();
            entries++;
            return next();
        }

        @Override
        public FileVisitResult visitFileFailed(Path file, IOException exc) {
            // 单个条目读不了（权限不足、刚被删）就跳过它继续数别的；
            // 默认实现会把异常抛出去，让整轮采样白跑。
            entries++;
            return next();
        }

        private FileVisitResult next() {
            if (bytes > maxBytes) {
                byteLimitHit = true;
                return FileVisitResult.TERMINATE;
            }
            if (entries > maxEntries) {
                entryLimitHit = true;
                return FileVisitResult.TERMINATE;
            }
            return FileVisitResult.CONTINUE;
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
     * <p>聚合上限**不在**这里做：RLIMIT_FSIZE 是单文件语义，换个 rlimit 变不出总量限制。
     * 总量由 {@link #inspectWorkDir} 的看门狗在每次判题期间采样封住（250 ms 一次，
     * 超 {@link #MAX_WORK_DIR_BYTES} 或 {@link #MAX_WORK_DIR_ENTRIES} 直接杀进程）。
     * 两者是互补的：{@code ulimit -f} 不需要调度器也能生效，但它挡不住「很多个小文件」；
     * 看门狗能挡总量，却是采样式的，两次采样之间的瞬时峰值它看不见。</p>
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
        watchdogExecutor.shutdownNow();
    }

    private record Drain(String text, boolean truncated, String error) {
    }
}
