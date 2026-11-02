package com.codedojo.question.submission.result;

import com.codedojo.judge.model.JudgeReport;
import com.codedojo.question.persistence.UserQuestionProgressMapper;
import com.codedojo.question.persistence.SubmissionResultMapper;
import com.codedojo.judge.model.JudgeCaseResult;
import com.codedojo.question.submission.model.entity.Submission;
import com.codedojo.question.submission.model.entity.SubmissionResult;
import com.codedojo.question.submission.lifecycle.SubmissionLifecycle;
import com.codedojo.question.model.entity.JudgeCase;
import com.codedojo.question.model.entity.UserQuestionProgress;
import com.codedojo.question.model.enums.Verdict;
import com.codedojo.question.submission.result.JudgeResultWriter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DuplicateKeyException;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 落库时的「结果 → 用例」对齐。
 *
 * <p>这里要澄清一个此前被高估的风险：提交判题链路上，用例列表是**读一次**、判题和落库
 * 用同一份，所以按下标对齐在当时的代码里并不会真的挂错。真正的问题是这种对齐是**隐式**的：
 * 一旦有人把判题与落库之间的用例读改成两次（或让判题并行/乱序返回），错位会静默发生且
 * 无从察觉。改成按用例身份对齐之后，这类错误会当场炸掉，而不是把结果写到别的用例名下。
 */
class JudgeResultWriterUnitTest {

    private final SubmissionResultMapper submissionResultMapper = mock(SubmissionResultMapper.class);
    private final UserQuestionProgressMapper userQuestionProgressMapper = mock(UserQuestionProgressMapper.class);
    private final SubmissionLifecycle submissionLifecycle = mock(SubmissionLifecycle.class);

    private final JudgeResultWriter writer =
            new JudgeResultWriter(submissionResultMapper, userQuestionProgressMapper, submissionLifecycle);

    @BeforeEach
    void allowLifecycleCompletion() {
        when(submissionLifecycle.completeOwned(any(), anyString(), any(Submission.class))).thenReturn(true);
    }

    @Test
    void rejectsResultWithoutCaseIdentity() {
        Submission submission = newSubmission();
        JudgeReport report = JudgeReport.graded(Verdict.AC,
                List.of(new JudgeCaseResult(null, Verdict.AC, "3", 5)), null);

        assertThatThrownBy(() -> writer.persist(submission, report, List.of(caseWithId(9L)), "worker-1"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("judgeCaseId");
    }

    @Test
    void rejectsResultWhoseCaseIsNotAmongTheCases() {
        Submission submission = newSubmission();
        JudgeReport report = JudgeReport.graded(Verdict.AC,
                List.of(new JudgeCaseResult(404L, Verdict.AC, "3", 5)), null);

        assertThatThrownBy(() -> writer.persist(submission, report, List.of(caseWithId(9L)), "worker-1"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("404");
    }

    @Test
    void writesEachResultUnderItsOwnCaseId() {
        Submission submission = newSubmission();
        JudgeReport report = JudgeReport.graded(Verdict.WA, List.of(
                new JudgeCaseResult(11L, Verdict.AC, "3", 5),
                new JudgeCaseResult(22L, Verdict.WA, "0", 6)), null);

        writer.persist(submission, report, List.of(caseWithId(11L), caseWithId(22L)), "worker-1");

        ArgumentCaptor<SubmissionResult> captor = ArgumentCaptor.forClass(SubmissionResult.class);
        verify(submissionResultMapper, times(2)).insert(captor.capture());
        assertThat(captor.getAllValues()).extracting(SubmissionResult::getJudgeCaseId)
                .containsExactly(11L, 22L);
        // 统计的单一真相源：总数是本次参与判题的用例数，通过数是明细里的 AC 数
        assertThat(submission.getPassedCount()).isEqualTo(1);
        assertThat(submission.getTotalCount()).isEqualTo(2);
    }

    /**
     * 并发首提同一道题：两条判题线程都读到「没有状态行」，输的那条 insert 会撞
     * {@code question_status} 的主键 {@code (user_id, question_id)}。
     *
     * <p>这个异常**不能往上抛**：它和刚写好的判题结果在同一个事务里，抛出去的结果是
     * 明细与终态一起回滚，任务随后重投，用户代码被白跑一遍（租约重试上限 3 次）。
     */
    @Test
    void losingTheQuestionStatusRaceKeepsTheJudgeResults() {
        Submission submission = newSubmission();
        JudgeReport report = JudgeReport.graded(Verdict.AC,
                List.of(new JudgeCaseResult(11L, Verdict.AC, "3", 5)), null);
        when(userQuestionProgressMapper.selectOne(any())).thenReturn(null);
        when(userQuestionProgressMapper.insert(any(UserQuestionProgress.class)))
                .thenThrow(new DuplicateKeyException("question_status.PRIMARY"));

        writer.persist(submission, report, List.of(caseWithId(11L)), "worker-1");

        verify(submissionResultMapper).insert(any(SubmissionResult.class));
        assertThat(submission.getVerdict()).isEqualTo("AC");
        verify(submissionLifecycle).completeOwned(1L, "worker-1", submission);
        // 输的一方退化成不看行的 UPDATE：本事务快照在更早的读取时就定了，
        // 看不到并发赢家刚提交的那行，所以不能再 selectOne 一次
        verify(userQuestionProgressMapper).update(isNull(), any());
    }

    private Submission newSubmission() {
        Submission submission = new Submission();
        submission.setId(1L);
        submission.setUserId(7L);
        submission.setQuestionId(3L);
        submission.setStatus("running");
        return submission;
    }

    private JudgeCase caseWithId(Long id) {
        JudgeCase judgeCase = new JudgeCase();
        judgeCase.setId(id);
        judgeCase.setInputText("1 2");
        judgeCase.setExpectedOutput("3");
        return judgeCase;
    }
}
