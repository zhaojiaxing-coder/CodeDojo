package com.codedojo.question.submission.worker;

import com.codedojo.question.model.enums.FailureReason;
import com.codedojo.question.submission.lifecycle.SubmissionLifecycle;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;

/**
 * 本地判题重试耗尽之后的收尾。
 *
 * <p>此前第三次失败只 {@code log.error} 然后 return，行仍停在 queued。在有了周期回收器
 * （StuckSubmissionReaper）之后这变得更糟：每 60 秒被重投一次、每轮再失败三次，
 * 永远不收敛，而用户端只看到「排队中」。
 */
class LocalJudgeTaskDispatcherTest {

    @Test
    @DisplayName("重试耗尽：写终态 failure_reason=SYSTEM_ERROR，而不是留在 queued")
    void marksSystemFailureAfterRetriesExhausted() {
        JudgeTaskProcessor processor = mock(JudgeTaskProcessor.class);
        doThrow(new RuntimeException("judge infra down")).when(processor).process(anyLong());
        SubmissionLifecycle lifecycle = mock(SubmissionLifecycle.class);
        LocalJudgeTaskDispatcher dispatcher = new LocalJudgeTaskDispatcher(processor, lifecycle);

        dispatcher.dispatch(7L);

        // 三次尝试之间有退避 sleep，给足时间
        verify(lifecycle, timeout(20_000))
                .finishUnownedQueued(7L, FailureReason.SYSTEM_ERROR);
    }

    @Test
    @DisplayName("队列拒绝任务时保留 queued，交给周期回收器，而不是批量判失败")
    void rejectedDispatchLeavesSubmissionQueued() throws Exception {
        JudgeTaskProcessor processor = mock(JudgeTaskProcessor.class);
        SubmissionLifecycle lifecycle = mock(SubmissionLifecycle.class);
        CountDownLatch workersStarted = new CountDownLatch(2);
        CountDownLatch releaseWorkers = new CountDownLatch(1);
        doAnswer(invocation -> {
            workersStarted.countDown();
            assertThat(releaseWorkers.await(10, TimeUnit.SECONDS)).isTrue();
            return null;
        }).when(processor).process(anyLong());
        LocalJudgeTaskDispatcher dispatcher = new LocalJudgeTaskDispatcher(processor, lifecycle);

        try {
            int capacity = LocalJudgeTaskDispatcher.WORKER_COUNT
                    + LocalJudgeTaskDispatcher.QUEUE_CAPACITY;
            for (long submissionId = 1; submissionId <= capacity; submissionId++) {
                dispatcher.dispatch(submissionId);
            }
            assertThat(workersStarted.await(5, TimeUnit.SECONDS)).isTrue();
            long rejectedSubmissionId = capacity + 1L;
            dispatcher.dispatch(rejectedSubmissionId);

            verify(lifecycle, never()).finishUnownedQueued(eq(rejectedSubmissionId), any());
        } finally {
            releaseWorkers.countDown();
            dispatcher.shutdown();
        }
    }
}
