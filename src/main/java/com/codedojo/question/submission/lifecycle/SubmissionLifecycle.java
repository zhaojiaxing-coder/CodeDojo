package com.codedojo.question.submission.lifecycle;

import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.codedojo.judge.model.FailureReason;
import com.codedojo.question.model.enums.SubmissionStatus;
import com.codedojo.question.mapper.SubmissionMapper;
import com.codedojo.question.submission.model.entity.Submission;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

/**
 * Submission 生命周期的唯一写入口。
 *
 * <p>状态迁移必须与租约条件在同一条 UPDATE 中完成，不能先把状态读进内存再判断。
 * worker、结果落库与回收器都通过这里的具名操作推进状态，避免各自复制条件更新。
 */
@Component
public class SubmissionLifecycle {

    private final SubmissionMapper submissionMapper;

    public SubmissionLifecycle(SubmissionMapper submissionMapper) {
        this.submissionMapper = submissionMapper;
    }

    /** queued，或租约已经失效的 running，才能被新的 worker 抢占。 */
    public boolean claim(Long submissionId, String workerToken, LocalDateTime leaseUntil) {
        LocalDateTime now = LocalDateTime.now();
        return submissionMapper.update(null, new UpdateWrapper<Submission>()
                .eq("id", submissionId)
                .and(wrapper -> wrapper.eq("status", SubmissionStatus.QUEUED.value)
                        .or(running -> running.eq("status", SubmissionStatus.RUNNING.value)
                                .and(expired -> expired.isNull("lease_until")
                                        .or().le("lease_until", now))))
                .set("status", SubmissionStatus.RUNNING.value)
                .set("worker_token", workerToken)
                .set("lease_until", leaseUntil)) == 1;
    }

    /** 只有仍持有当前租约的 worker 才能把任务释放回队列。 */
    public boolean release(Long submissionId, String workerToken) {
        return submissionMapper.update(null, new UpdateWrapper<Submission>()
                .eq("id", submissionId)
                .eq("status", SubmissionStatus.RUNNING.value)
                .eq("worker_token", workerToken)
                .set("status", SubmissionStatus.QUEUED.value)
                .set("worker_token", null)
                .set("lease_until", null)) == 1;
    }

    /** 持有当前租约的 worker 写入正常判题结果与终态。 */
    public boolean completeIfOwned(Long submissionId, String workerToken, Submission completion) {
        return submissionMapper.update(null, new UpdateWrapper<Submission>()
                .eq("id", submissionId)
                .eq("status", SubmissionStatus.RUNNING.value)
                .eq("worker_token", workerToken)
                .set("status", SubmissionStatus.DONE.value)
                .set("verdict", completion.getVerdict())
                .set("failure_reason", completion.getFailureReason())
                .set("time_ms", completion.getTimeMs())
                .set("compile_error", completion.getCompileError())
                .set("passed_count", completion.getPassedCount())
                .set("total_count", completion.getTotalCount())
                .set("worker_token", null)
                .set("lease_until", null)) == 1;
    }

    /** 持有当前租约的 worker 确认平台侧无法形成判题结果。 */
    public boolean failIfOwned(Long submissionId, String workerToken, FailureReason reason) {
        return submissionMapper.update(null, new UpdateWrapper<Submission>()
                .eq("id", submissionId)
                .eq("status", SubmissionStatus.RUNNING.value)
                .eq("worker_token", workerToken)
                .set("status", SubmissionStatus.DONE.value)
                .set("verdict", null)
                .set("failure_reason", reason.name())
                .set("worker_token", null)
                .set("lease_until", null)) == 1;
    }

    /** 本地重试耗尽时只结算无人持有的 queued 行，不能覆盖其他 worker。 */
    public boolean failIfUnclaimed(Long submissionId, FailureReason reason) {
        return submissionMapper.update(null, new UpdateWrapper<Submission>()
                .eq("id", submissionId)
                .eq("status", SubmissionStatus.QUEUED.value)
                .isNull("worker_token")
                .set("status", SubmissionStatus.DONE.value)
                .set("verdict", null)
                .set("failure_reason", reason.name())) == 1;
    }

    /** 把已完成的提交退回队列，并清空上一次的判题结果字段。 */
    public boolean requeueForRejudge(Long submissionId) {
        return submissionMapper.update(null, new UpdateWrapper<Submission>()
                .eq("id", submissionId)
                .eq("status", SubmissionStatus.DONE.value)
                .set("status", SubmissionStatus.QUEUED.value)
                .set("verdict", null)
                .set("failure_reason", null)
                .set("time_ms", null)
                .set("compile_error", null)
                .set("passed_count", null)
                .set("total_count", null)
                .set("worker_token", null)
                .set("lease_until", null)) == 1;
    }

    /** 批量回收租约失效的 running 行。 */
    public int requeueExpired(LocalDateTime now) {
        return submissionMapper.update(null, new UpdateWrapper<Submission>()
                .eq("status", SubmissionStatus.RUNNING.value)
                .and(wrapper -> wrapper.isNull("lease_until").or().le("lease_until", now))
                .set("status", SubmissionStatus.QUEUED.value)
                .set("worker_token", null)
                .set("lease_until", null));
    }
}
