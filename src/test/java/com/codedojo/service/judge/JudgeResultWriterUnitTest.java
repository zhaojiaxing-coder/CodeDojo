package com.codedojo.service.judge;

import com.codedojo.judge.model.JudgeReport;
import com.codedojo.mapper.QuestionStatusMapper;
import com.codedojo.mapper.SubmissionMapper;
import com.codedojo.mapper.SubmissionResultMapper;
import com.codedojo.model.dto.judge.CaseResult;
import com.codedojo.model.entity.judge.Submission;
import com.codedojo.model.entity.judge.SubmissionResult;
import com.codedojo.model.entity.question.JudgeCase;
import com.codedojo.model.enums.Verdict;
import com.codedojo.service.judge.impl.JudgeResultWriter;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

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
    private final SubmissionMapper submissionMapper = mock(SubmissionMapper.class);
    private final QuestionStatusMapper questionStatusMapper = mock(QuestionStatusMapper.class);

    private final JudgeResultWriter writer =
            new JudgeResultWriter(submissionResultMapper, submissionMapper, questionStatusMapper);

    @Test
    void rejectsResultWithoutCaseIdentity() {
        Submission s = newSubmission();
        JudgeReport report = JudgeReport.graded(Verdict.AC,
                List.of(new CaseResult(null, Verdict.AC, "3", 5)), null);

        assertThatThrownBy(() -> writer.persist(s, report, List.of(caseWithId(9L))))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("judgeCaseId");
    }

    @Test
    void rejectsResultWhoseCaseIsNotAmongTheCases() {
        Submission s = newSubmission();
        JudgeReport report = JudgeReport.graded(Verdict.AC,
                List.of(new CaseResult(404L, Verdict.AC, "3", 5)), null);

        assertThatThrownBy(() -> writer.persist(s, report, List.of(caseWithId(9L))))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("404");
    }

    @Test
    void writesEachResultUnderItsOwnCaseId() {
        Submission s = newSubmission();
        JudgeReport report = JudgeReport.graded(Verdict.WA, List.of(
                new CaseResult(11L, Verdict.AC, "3", 5),
                new CaseResult(22L, Verdict.WA, "0", 6)), null);

        writer.persist(s, report, List.of(caseWithId(11L), caseWithId(22L)));

        ArgumentCaptor<SubmissionResult> captor = ArgumentCaptor.forClass(SubmissionResult.class);
        verify(submissionResultMapper, times(2)).insert(captor.capture());
        assertThat(captor.getAllValues()).extracting(SubmissionResult::getJudgeCaseId)
                .containsExactly(11L, 22L);
        // 统计的单一真相源：总数是本次参与判题的用例数，通过数是明细里的 AC 数
        assertThat(s.getPassedCount()).isEqualTo(1);
        assertThat(s.getTotalCount()).isEqualTo(2);
    }

    private Submission newSubmission() {
        Submission s = new Submission();
        s.setId(1L);
        s.setUserId(7L);
        s.setQuestionId(3L);
        s.setStatus("running");
        return s;
    }

    private JudgeCase caseWithId(Long id) {
        JudgeCase c = new JudgeCase();
        c.setId(id);
        c.setInputText("1 2");
        c.setExpectedOutput("3");
        return c;
    }
}
