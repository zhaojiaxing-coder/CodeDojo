package com.codedojo.question.submission.lifecycle;

import com.codedojo.question.persistence.SubmissionMapper;
import com.codedojo.question.submission.model.entity.Submission;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@Transactional
class SubmissionLifecycleTest {

    @Autowired
    private SubmissionLifecycle submissionLifecycle;

    @Autowired
    private SubmissionMapper submissionMapper;

    @Test
    void claimAndReleaseRespectTheWorkerLease() {
        Submission submission = new Submission();
        submission.setUserId(1L);
        submission.setQuestionId(1L);
        submission.setCode("class Main {}");
        submission.setLanguage("Java");
        submission.setStatus("queued");
        submissionMapper.insert(submission);

        String workerToken = UUID.randomUUID().toString();
        LocalDateTime leaseUntil = LocalDateTime.now().plusMinutes(5);

        assertThat(submissionLifecycle.claim(submission.getId(), workerToken, leaseUntil)).isTrue();
        assertThat(submissionLifecycle.claim(submission.getId(), "other-worker", leaseUntil)).isFalse();

        Submission claimed = submissionMapper.selectById(submission.getId());
        assertThat(claimed.getStatus()).isEqualTo("running");
        assertThat(claimed.getWorkerToken()).isEqualTo(workerToken);

        assertThat(submissionLifecycle.release(submission.getId(), "stale-worker")).isFalse();
        assertThat(submissionLifecycle.release(submission.getId(), workerToken)).isTrue();

        Submission released = submissionMapper.selectById(submission.getId());
        assertThat(released.getStatus()).isEqualTo("queued");
        assertThat(released.getWorkerToken()).isNull();
        assertThat(released.getLeaseUntil()).isNull();

    }
}
