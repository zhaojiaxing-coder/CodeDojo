package com.codedojo.judge.executor;

import com.codedojo.judge.model.ExecutionRequest;
import com.codedojo.judge.model.ExecutionResult;
import lombok.AllArgsConstructor;
import lombok.Data;
import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

@Component
public class ProcessExecutor implements JudgeExecutor {
    @Override
    public ExecutionResult execute(ExecutionRequest req) {
        try {
            ProcessBuilder pb = new ProcessBuilder(req.getCommand());
            pb.directory(Path.of(req.getWorkDir()).toFile());
            Process p = pb.start();

            try (var os = p.getOutputStream()) {
                os.write(req.getStdin().getBytes(StandardCharsets.UTF_8));
            }

            var outF = drain(p.getInputStream(), req.getMaxOutputBytes());
            var errF = drain(p.getErrorStream(), req.getMaxOutputBytes());

            boolean timedOut = !p.waitFor(req.getTimeoutMs(), TimeUnit.MILLISECONDS);
            if (timedOut) {
                p.descendants().forEach(ProcessHandle::destroyForcibly);
                p.destroyForcibly();
            }

            Drain out = outF.get(2, TimeUnit.SECONDS);
            Drain err = errF.get(2, TimeUnit.SECONDS);
            return new ExecutionResult(timedOut ? -1 : p.exitValue(), timedOut,
                    out.getText(), err.getText(), out.isTruncated() || err.isTruncated());
        } catch (Exception e) {
            return new ExecutionResult(-1, false, "", e.getMessage(), false);
        }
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
            } catch (IOException ignored) {
            }
            return new Drain(buf.toString(StandardCharsets.UTF_8), truncated);
        });
    }

    @Data
    @AllArgsConstructor
    private static class Drain {
        private String text;
        private boolean truncated;
    }
}
