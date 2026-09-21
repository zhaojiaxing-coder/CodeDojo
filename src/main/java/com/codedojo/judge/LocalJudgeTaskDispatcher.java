package com.codedojo.judge;

import com.codedojo.judge.kafka.JudgeConstants;
import com.codedojo.mapper.SubmissionMapper;
import com.codedojo.model.entity.judge.Submission;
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
    private final ExecutorService executor = Executors.newFixedThreadPool(2, r -> {
        Thread thread = new Thread(r, "local-judge-worker");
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
                submission.setFailureReason(com.codedojo.model.enums.FailureReason.SYSTEM_ERROR.name());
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
