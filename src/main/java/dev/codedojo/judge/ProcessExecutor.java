package dev.codedojo.judge;

import org.springframework.stereotype.Component;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

@Component
public class ProcessExecutor implements JudgeExecutor {
    @Override
    public ExecutionResult execute(ExecutionRequest req) {
        try {
            ProcessBuilder pb = new ProcessBuilder(req.command());
            pb.directory(Path.of(req.workDir()).toFile());
            Process p = pb.start();

            try (var os = p.getOutputStream()) {
                os.write(req.stdin().getBytes(StandardCharsets.UTF_8));
            }

            var outF = drain(p.getInputStream(), req.maxOutputBytes());
            var errF = drain(p.getErrorStream(), req.maxOutputBytes());

            boolean timedOut = !p.waitFor(req.timeoutMs(), TimeUnit.MILLISECONDS);
            if (timedOut) {
                p.descendants().forEach(ProcessHandle::destroyForcibly);
                p.destroyForcibly();
            }

            Drain out = outF.get(2, TimeUnit.SECONDS);
            Drain err = errF.get(2, TimeUnit.SECONDS);
            return new ExecutionResult(timedOut ? -1 : p.exitValue(), timedOut,
                    out.text(), err.text(), out.truncated() || err.truncated());
        } catch (Exception e) {
            return new ExecutionResult(-1, false, "", e.getMessage(), false);
        }
    }

    private CompletableFuture<Drain> drain(InputStream in, long max) {
        return CompletableFuture.supplyAsync(() -> {
            StringBuilder sb = new StringBuilder();
            boolean truncated = false;
            try (var r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
                String line;
                while ((line = r.readLine()) != null) {
                    if (sb.length() + line.length() + 1 > max) {
                        truncated = true;
                        break;
                    }
                    sb.append(line).append('\n');
                }
            } catch (IOException ignored) {
            }
            return new Drain(sb.toString(), truncated);
        });
    }

    private record Drain(String text, boolean truncated) {
    }
}
