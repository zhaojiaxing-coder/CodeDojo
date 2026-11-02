package com.codedojo.question.submission.worker;

import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.codedojo.question.submission.worker.kafka.JudgeConstants;
import com.codedojo.question.persistence.SubmissionMapper;
import com.codedojo.question.submission.model.entity.Submission;
import com.codedojo.question.model.enums.FailureReason;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import jakarta.annotation.PreDestroy;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;

/** 本地模式的轻量异步派发器，保持提交接口与部署模式一致。 */
@Slf4j
@Component
@Profile("local")
public class LocalJudgeTaskDispatcher implements JudgeTaskDispatcher {
    private final JudgeTaskProcessor processor;
    private final SubmissionMapper submissionMapper;
    private final ExecutorService executor = Executors.newFixedThreadPool(2, runnable -> {
        Thread thread = new Thread(runnable, "local-judge-worker");
        thread.setDaemon(false);
        return thread;
    });
    private static final int MAX_ATTEMPTS = 3;
    private static final long RETRY_DELAY_MS = 500L;

    public LocalJudgeTaskDispatcher(JudgeTaskProcessor processor, SubmissionMapper submissionMapper) {
        this.processor = processor;
        this.submissionMapper = submissionMapper;
    }

    @Override
    public void dispatch(Long submissionId) {
        try {
            executor.submit(() -> processWithRetry(submissionId));
        } catch (RejectedExecutionException e) {
            Submission submission = submissionMapper.selectById(submissionId);
            if (submission != null) {
                submission.setStatus(JudgeConstants.STATUS_DONE);
                submission.setVerdict(null);
                submission.setFailureReason(com.codedojo.question.model.enums.FailureReason.SYSTEM_ERROR.name());
                submission.setWorkerToken(null);
                submission.setLeaseUntil(null);
                submissionMapper.updateById(submission);
            }
            throw new IllegalStateException("本地判题队列已关闭", e);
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
     * <p>不这么做行会一直停在 queued，而 {@code StuckSubmissionReaper} 每 60 秒重投一次、
     * 每一轮又失败三次——永不收敛，用户端只看到「排队中」。守卫
     * {@code status='queued' AND worker_token IS NULL} 保证只结算确实无人持有的行，
     * 不会覆盖别的 worker 正在判的任务。
     *
     * <p>必须用 {@code UpdateWrapper.set} 而不是实体：实体里的 null 会被 MyBatis-Plus
     * 默认字段策略整列丢掉（本轮在真库上验证过这个坑）。
     */
    private void markSystemFailure(Long submissionId) {
        submissionMapper.update(null, new UpdateWrapper<Submission>()
                .eq("id", submissionId)
                .eq("status", JudgeConstants.STATUS_QUEUED)
                .isNull("worker_token")
                .set("status", JudgeConstants.STATUS_DONE)
                .set("verdict", null)
                .set("failure_reason", FailureReason.SYSTEM_ERROR.name()));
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
