package com.codedojo.question.submission.worker;

import com.codedojo.question.mapper.SubmissionMapper;
import com.codedojo.question.model.enums.SubmissionStatus;
import com.codedojo.question.submission.model.entity.Submission;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 租约回收跑在真库上：这一条正是「单元测试结构上看不见」的那类缺陷——
 * MyBatis-Plus 默认的字段策略会丢掉实体里的 null，所以用实体做 UPDATE 时
 * 「把 worker_token 重置为 NULL」这句写了等于没写，只有真实 SQL 能证伪。
 */
@SpringBootTest
class StaleSubmissionRecoveryJobTest {

    @Autowired
    private SubmissionMapper submissionMapper;
    @Autowired
    private StaleSubmissionRecoveryJob recoveryJob;

    private Long insertRunning(String token, LocalDateTime leaseUntil) {
        Submission submission = new Submission();
        submission.setUserId(1L);
        submission.setQuestionId(1L);
        submission.setCode("public class Main{}");
        submission.setLanguage("Java");
        submission.setStatus(SubmissionStatus.RUNNING.value);
        submission.setWorkerToken(token);
        submission.setLeaseUntil(leaseUntil);
        submissionMapper.insert(submission);
        return submission.getId();
    }

    private Submission reload(Long id) {
        return submissionMapper.selectById(id);
    }

    @Test
    @DisplayName("租约已过期的 running 被退回 queued，且 token 与租约真的被写成 NULL")
    void requeuesExpiredLeaseAndActuallyClearsTheColumns() {
        Long id = insertRunning("stale-worker", LocalDateTime.now().minusMinutes(1));

        int reclaimed = recoveryJob.requeueExpiredLeases();

        assertThat(reclaimed).isGreaterThan(0);
        Submission after = reload(id);
        assertThat(after.getStatus()).isEqualTo(SubmissionStatus.QUEUED.value);
        // 旧写法用实体做 UPDATE（reset.setWorkerToken(null)），在默认字段策略下这两列
        // 根本不会出现在 SET 子句里：状态回到了 queued，脏 token 与脏租约却留在行上。
        assertThat(after.getWorkerToken())
                .as("租约被回收后必须清干净，否则旧 worker 还能冒充持有者").isNull();
        assertThat(after.getLeaseUntil()).isNull();
    }

    @Test
    @DisplayName("有效租约不会被抢：滚动发布与并行 worker 都不能误夺正在判的任务")
    void leavesLiveLeaseAlone() {
        Long id = insertRunning("busy-worker", LocalDateTime.now().plusMinutes(5));

        recoveryJob.requeueExpiredLeases();

        Submission after = reload(id);
        assertThat(after.getStatus()).isEqualTo(SubmissionStatus.RUNNING.value);
        assertThat(after.getWorkerToken()).isEqualTo("busy-worker");
    }
}
