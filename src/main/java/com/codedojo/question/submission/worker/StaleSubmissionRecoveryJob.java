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

/**
 * 卡死提交的唯一回收者。
 *
 * <p>改造前这条链上有两处 {@code @EventListener(ApplicationReadyEvent.class)} 兜底
 * （local 的 {@code LocalJudgeTaskDispatcher} 与 deploy 的 {@code JudgeProducer} 各一份，
 * 逻辑重复且会漂移），而它们只扫「租约已过期或没有租约」的 running 行——崩溃时租约还留在
 * 未来的那一类，要等到下次重启且恰好过期才会被回收，用户端就是永久转圈。收进一个周期任务
 * 之后，「只在启动时扫一次」这个隐含的死线就不存在了。
 *
 * <p>重复投递是安全的：认领走 {@code JudgeTaskProcessor} 里那条
 * 「queued → running」的条件更新，同一个提交只会有一个 worker 拿得到。
 */
@Slf4j
@Component
public class StaleSubmissionRecoveryJob {

    private final SubmissionMapper submissionMapper;
    private final JudgeTaskDispatcher dispatcher;
    private final SubmissionLifecycle submissionLifecycle;
    /**
     * 只重投「已经 queued 超过这么久」的行。刚提交的那条由 submit 路径自己投递，
     * 不必等回收器；留出宽限是为了不把每一次正常提交都重复投一遍。
     */
    private final long staleGraceMs;

    /** 新配置键优先；旧 reaper 键继续生效，避免已有部署在升级时悄悄回退到默认值。 */
    public StaleSubmissionRecoveryJob(
            SubmissionMapper submissionMapper,
            JudgeTaskDispatcher dispatcher,
            SubmissionLifecycle submissionLifecycle,
            @Value("${judge.stale-recovery-grace-ms:${judge.reaper-stale-grace-ms:120000}}")
            long staleGraceMs) {
        this.submissionMapper = submissionMapper;
        this.dispatcher = dispatcher;
        this.submissionLifecycle = submissionLifecycle;
        this.staleGraceMs = staleGraceMs;
    }

    /**
     * 把 running 且租约已失效的提交退回 queued。
     *
     * <p>必须用 {@code UpdateWrapper.set(col, null)}：实体里放 null 再 {@code update(entity, wrapper)}
     * 会被 MyBatis-Plus 的默认字段策略整列丢掉，SET 子句里根本不出现这两列——
     * 写了「重置租约」其实没重置，这一点只有真库测得出来。
     *
     * @return 被回收的行数
     */
    public int requeueExpiredLeases() {
        return submissionLifecycle.requeueExpired(LocalDateTime.now());
    }

    /** 启动后立刻扫一次：等价于原来那两处启动兜底，但只有一份实现。 */
    @EventListener(ApplicationReadyEvent.class)
    public void recoverOnStartup() {
        recoverStaleSubmissions(0);
    }

    @Scheduled(
            fixedDelayString = "${judge.stale-recovery-fixed-delay-ms:${judge.reaper-fixed-delay-ms:60000}}",
            initialDelayString = "${judge.stale-recovery-initial-delay-ms:${judge.reaper-initial-delay-ms:60000}}")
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
