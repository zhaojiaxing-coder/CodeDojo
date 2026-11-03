package com.codedojo.question.submission.worker;

import com.codedojo.question.model.enums.FailureReason;
import com.codedojo.question.submission.lifecycle.SubmissionLifecycle;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import jakarta.annotation.PreDestroy;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/** 本地模式的轻量异步派发器，保持提交接口与部署模式一致。 */
@Slf4j
@Component
@Profile("local")
public class LocalJudgeTaskDispatcher implements JudgeTaskDispatcher {
    static final int WORKER_COUNT = 2;
    static final int QUEUE_CAPACITY = 100;
    private final JudgeTaskProcessor processor;
    private final SubmissionLifecycle submissionLifecycle;
    private final ExecutorService executor = new ThreadPoolExecutor(
            WORKER_COUNT,
            WORKER_COUNT,
            0L,
            TimeUnit.MILLISECONDS,
            new ArrayBlockingQueue<>(QUEUE_CAPACITY),
            runnable -> {
                Thread thread = new Thread(runnable, "local-judge-worker");
                thread.setDaemon(false);
                return thread;
            });
    private static final int MAX_ATTEMPTS = 3;
    private static final long RETRY_DELAY_MS = 500L;

    public LocalJudgeTaskDispatcher(JudgeTaskProcessor processor, SubmissionLifecycle submissionLifecycle) {
        this.processor = processor;
        this.submissionLifecycle = submissionLifecycle;
    }

    @Override
    public void dispatch(Long submissionId) {
        try {
            executor.submit(() -> processWithRetry(submissionId));
        } catch (RejectedExecutionException e) {
            // 队列满只表示暂时接不下；保留 queued，让周期回收器稍后重投。
            // 在这里直接判 SYSTEM_ERROR 会在启动恢复大量积压时成批失败。
            log.warn("local judge queue rejected submission, leave queued: submissionId={}, reason={}",
                    submissionId, e.toString());
        }
    }

    private void processWithRetry(Long submissionId) {
        for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
            try {
                processor.process(submissionId);
                return;
            } catch (RuntimeException e) {
                if (attempt == MAX_ATTEMPTS) {
                    log.error("local judge failed after retries: submissionId={}", submissionId, e);
                    markSystemFailure(submissionId);
                    return;
                }
                try {
                    Thread.sleep(RETRY_DELAY_MS * attempt);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    return;
                }
            }
        }
    }

    /**
     * 重试耗尽：结算成平台侧失败。
     *
     * <p>不这么做行会一直停在 queued，而 {@code StaleSubmissionRecoveryJob} 每 60 秒重投一次、
     * 每一轮又失败三次——永不收敛，用户端只看到「排队中」。守卫
     * {@code status='queued' AND worker_token IS NULL} 保证只结算确实无人持有的行，
     * 不会覆盖别的 worker 正在判的任务。
     *
     * <p>具体 SQL 条件由 {@link SubmissionLifecycle} 独占维护。
     */
    private void markSystemFailure(Long submissionId) {
        submissionLifecycle.failIfUnclaimed(submissionId, FailureReason.SYSTEM_ERROR);
    }

    @PreDestroy
    public void shutdown() {
        executor.shutdown();
        try {
            if (!executor.awaitTermination(30, TimeUnit.SECONDS)) {
                executor.shutdownNow();
            }
        } catch (InterruptedException e) {
            executor.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }
}
