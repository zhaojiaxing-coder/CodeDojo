package com.codedojo.question.submission.worker;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.codedojo.question.submission.worker.JudgeTaskDispatcher;
import com.codedojo.question.model.enums.SubmissionStatus;
import com.codedojo.question.mapper.SubmissionMapper;
import com.codedojo.question.submission.model.entity.Submission;
import com.codedojo.question.submission.lifecycle.SubmissionLifecycle;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.List;

/** 卡死提交的唯一回收者。 */
@Slf4j
@Component
public class StaleSubmissionRecoveryJob {

    private final SubmissionMapper submissionMapper;
    private final JudgeTaskDispatcher dispatcher;
    private final SubmissionLifecycle submissionLifecycle;
    /** 只重投「已经 queued 超过这么久」的行。 */
    private final long staleGraceMs;

    public StaleSubmissionRecoveryJob(
            SubmissionMapper submissionMapper,
            JudgeTaskDispatcher dispatcher,
            SubmissionLifecycle submissionLifecycle,
            @Value("${judge.stale-recovery-grace-ms:120000}")
            long staleGraceMs) {
        this.submissionMapper = submissionMapper;
        this.dispatcher = dispatcher;
        this.submissionLifecycle = submissionLifecycle;
        this.staleGraceMs = staleGraceMs;
    }

    /** 把 running 且租约已失效的提交退回 queued。 */
    public int requeueExpiredLeases() {
        return submissionLifecycle.requeueExpired(LocalDateTime.now());
    }

    /** 启动后立刻扫一次：等价于原来那两处启动兜底，但只有一份实现。 */
    @EventListener(ApplicationReadyEvent.class)
    public void recoverOnStartup() {
        recoverStaleSubmissions(0);
    }

    @Scheduled(
            fixedDelayString = "${judge.stale-recovery-fixed-delay-ms:60000}",
            initialDelayString = "${judge.stale-recovery-initial-delay-ms:60000}")
    public void recoverOnSchedule() {
        recoverStaleSubmissions(staleGraceMs);
    }

    /** @param graceMs queued 状态宽限多久才算「该投而没投出去」；0 表示全量重投（启动用） */
    void recoverStaleSubmissions(long graceMs) {
        int reclaimed = requeueExpiredLeases();
        if (reclaimed > 0) {
            log.warn("回收失效租约的判题任务: {} 条", reclaimed);
        }
        List<Submission> pending = submissionMapper.selectList(new QueryWrapper<Submission>()
                .eq("status", SubmissionStatus.QUEUED.value)
                .le(graceMs > 0, "created_at", LocalDateTime.now().minusNanos(graceMs * 1_000_000L))
                .select("id")
                .orderByAsc("id")
                .last("LIMIT 1000"));
        pending.forEach(submission -> dispatcher.dispatch(submission.getId()));
    }
}
