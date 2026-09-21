package com.codedojo.judge.executor;

import com.codedojo.judge.model.ExecutionRequest;
import com.codedojo.judge.model.ExecutionFailureReason;
import com.codedojo.judge.model.ExecutionResult;
import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

@Component
public class ProcessExecutor implements JudgeExecutor {
    @Override
    public ExecutionResult execute(ExecutionRequest req) {
        Process p = null;
        try {
            ProcessBuilder pb = new ProcessBuilder(req.getCommand());
            pb.directory(Path.of(req.getWorkDir()).toFile());
            // 这里跑的是用户提交的任意代码：环境必须清空，否则 `env` 一条就把数据库口令和
            // JWT 密钥交出去了。只留两条，且都是刻意选的：
            //   PATH —— javac/java/python3/node/go 全靠它定位，去掉就等于所有语言退化成
            //            PROCESS_START_FAILED；
            //   HOME —— 指向本次判题的工作目录。工具链需要一个可写的 HOME（`go build` 在
            //            HOME 与 GOCACHE 都没有时直接拒绝编译），指到 workDir 之后编译缓存
            //            不再跨提交共享，也写不进宿主真实家目录。
            String path = pb.environment().get("PATH");
            pb.environment().clear();
            pb.environment().put("PATH", path == null ? "/usr/bin:/bin" : path);
            pb.environment().put("HOME", req.getWorkDir());
            p = pb.start();

            try (var os = p.getOutputStream()) {
                os.write((req.getStdin() == null ? "" : req.getStdin()).getBytes(StandardCharsets.UTF_8));
            }

            var outF = drain(p.getInputStream(), req.getMaxOutputBytes());
            var errF = drain(p.getErrorStream(), req.getMaxOutputBytes());

            boolean timedOut = !p.waitFor(req.getTimeoutMs(), TimeUnit.MILLISECONDS);
            // 无条件回收后代，不能只在超时时做：用户代码 `sleep 8 & echo done` 这种
            // fork 后自身正常退出是常见写法，后台进程还攥着管道写端，read() 就永远不返回，
            // 于是用户的 AC 被判成 PROCESS_IO_FAILED 走平台重投。
            destroy(p);

            Drain out = outF.get(2, TimeUnit.SECONDS);
            Drain err = errF.get(2, TimeUnit.SECONDS);
            if (out.error() != null || err.error() != null) {
                return ExecutionResult.infrastructureFailure(ExecutionFailureReason.PROCESS_IO_FAILED,
                        firstNonBlank(out.error(), err.error()));
            }
            return new ExecutionResult(timedOut ? -1 : p.exitValue(), timedOut,
                    out.text(), err.text(), out.truncated() || err.truncated());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            destroy(p);
            return ExecutionResult.infrastructureFailure(ExecutionFailureReason.PROCESS_WAIT_FAILED,
                    messageOf(e));
        } catch (IOException e) {
            destroy(p);
            ExecutionFailureReason reason = p == null
                    ? ExecutionFailureReason.PROCESS_START_FAILED
                    : ExecutionFailureReason.PROCESS_IO_FAILED;
            return ExecutionResult.infrastructureFailure(reason, messageOf(e));
        } catch (ExecutionException | TimeoutException | RuntimeException e) {
            destroy(p);
            return ExecutionResult.infrastructureFailure(ExecutionFailureReason.PROCESS_IO_FAILED,
                    messageOf(e));
        }
    }

    private void destroy(Process p) {
        if (p == null) {
            return;
        }
        p.descendants().forEach(ProcessHandle::destroyForcibly);
        p.destroyForcibly();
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
    private CompletableFuture<Drain> drain(InputStream in, long max) {
        return CompletableFuture.supplyAsync(() -> {
            ByteArrayOutputStream buf = new ByteArrayOutputStream();
            boolean truncated = false;
            try (in) {
                byte[] chunk = new byte[8192];
                int n;
                while ((n = in.read(chunk)) != -1) {
                    long remaining = max - buf.size();
                    if (remaining <= 0) {
                        truncated = true;
                        break;
                    }
                    int keep = (int) Math.min(n, remaining);
                    buf.write(chunk, 0, keep);
                    if (keep < n) {
                        truncated = true;
                        break;
                    }
                }
            } catch (IOException e) {
                return new Drain(buf.toString(StandardCharsets.UTF_8), truncated, e.getMessage());
            }
            return new Drain(buf.toString(StandardCharsets.UTF_8), truncated, null);
        });
    }

    private record Drain(String text, boolean truncated, String error) {
    }
}
