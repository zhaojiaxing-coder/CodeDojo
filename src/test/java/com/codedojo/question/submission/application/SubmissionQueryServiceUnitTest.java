package com.codedojo.question.submission.application;

import com.codedojo.common.BizException;
import com.codedojo.common.ErrorCode;
import com.codedojo.question.browse.application.QuestionLookupService;
import com.codedojo.question.model.entity.JudgeCase;
import com.codedojo.question.model.entity.Question;
import com.codedojo.question.persistence.JudgeCaseMapper;
import com.codedojo.question.persistence.QuestionMapper;
import com.codedojo.question.persistence.SubmissionMapper;
import com.codedojo.question.persistence.SubmissionResultMapper;
import com.codedojo.question.submission.model.dto.SubmissionVO;
import com.codedojo.question.submission.model.entity.Submission;
import com.codedojo.question.submission.model.entity.SubmissionResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class SubmissionQueryServiceUnitTest {

    private final SubmissionMapper submissionMapper = mock(SubmissionMapper.class);
    private final SubmissionResultMapper submissionResultMapper = mock(SubmissionResultMapper.class);
    private final JudgeCaseMapper judgeCaseMapper = mock(JudgeCaseMapper.class);
    private final QuestionMapper questionMapper = mock(QuestionMapper.class);
    private final QuestionLookupService questionLookupService = mock(QuestionLookupService.class);
    private SubmissionQueryService service;

    @BeforeEach
    void setUp() {
        service = new SubmissionQueryService(submissionMapper, submissionResultMapper,
                judgeCaseMapper, questionMapper, questionLookupService);
    }

    @Test
    void nonOfficialCaseContentIsSentWithItsSource() {
        Submission submission = submission(7L, 42L, "done");
        when(submissionMapper.selectById(7L)).thenReturn(submission);
        when(questionMapper.selectById(1L)).thenReturn(question());
        when(submissionResultMapper.selectList(any())).thenReturn(List.of(
                result(101L, "AC", null),
                result(102L, "WA", "107")));
        when(judgeCaseMapper.selectList(any())).thenReturn(List.of(
                judgeCase(101L, "official", "1 2", "3"),
                judgeCase(102L, "ai", "9 99", "108")));

        SubmissionVO submissionVO = service.getSubmission(7L, 42L);

        assertThat(submissionVO.getResults()).hasSize(2);
        assertThat(submissionVO.getResults().get(1).getSource()).isEqualTo("ai");
        assertThat(submissionVO.getResults().get(1).getInput()).isEqualTo("9 99");
        assertThat(submissionVO.getResults().get(1).getExpected()).isEqualTo("108");
        assertThat(submissionVO.getFailedCase()).isNotNull();
    }

    @Test
    void deletedCaseLeavesNullsInsteadOfEmptyStrings() {
        when(submissionMapper.selectById(8L)).thenReturn(submission(8L, 42L, "done"));
        when(questionMapper.selectById(1L)).thenReturn(question());
        when(submissionResultMapper.selectList(any())).thenReturn(List.of(result(102L, "WA", "107")));
        when(judgeCaseMapper.selectList(any())).thenReturn(List.of());

        SubmissionVO submissionVO = service.getSubmission(8L, 42L);

        assertThat(submissionVO.getResults().get(0).getSource()).isNull();
        assertThat(submissionVO.getResults().get(0).getInput()).isNull();
        assertThat(submissionVO.getResults().get(0).getExpected()).isNull();
        assertThat(submissionVO.getResults().get(0).getActualOutput()).isEqualTo("107");
    }

    @Test
    void rejectsSubmissionOwnedByAnotherUser() {
        when(submissionMapper.selectById(5L)).thenReturn(submission(5L, 2L, "done"));

        assertThatThrownBy(() -> service.getSubmission(5L, 1L))
                .isInstanceOf(BizException.class)
                .satisfies(e -> assertThat(((BizException) e).code).isEqualTo(ErrorCode.SUBMISSION_NOT_FOUND.code));
    }

    @Test
    void detailReturnsStoredCountsAndCode() {
        Submission submission = submission(5L, 1L, "done");
        submission.setCode("secret");
        submission.setPassedCount(1);
        submission.setTotalCount(3);
        when(submissionMapper.selectById(5L)).thenReturn(submission);
        when(questionMapper.selectById(1L)).thenReturn(question());
        when(submissionResultMapper.selectList(any())).thenReturn(List.of());

        SubmissionVO submissionVO = service.getSubmission(5L, 1L);

        assertThat(submissionVO.getCode()).isEqualTo("secret");
        assertThat(submissionVO.getPassedCount()).isEqualTo(1);
        assertThat(submissionVO.getTotalCount()).isEqualTo(3);
    }

    @Test
    void historyOmitsCodeAndResultDetails() {
        Submission submission = submission(6L, 1L, "done");
        submission.setCode("secret");
        when(questionLookupService.requireQuestion("two-sum")).thenReturn(question());
        when(submissionMapper.selectList(any())).thenReturn(List.of(submission));

        var submissionVOs = service.listSubmissions("two-sum", 1L);

        assertThat(submissionVOs).hasSize(1);
        assertThat(submissionVOs.get(0).getCode()).isNull();
        assertThat(submissionVOs.get(0).getResults()).isEmpty();
    }

    private Submission submission(Long id, Long userId, String status) {
        Submission submission = new Submission();
        submission.setId(id);
        submission.setUserId(userId);
        submission.setQuestionId(1L);
        submission.setStatus(status);
        return submission;
    }

    private Question question() {
        Question question = new Question();
        question.setId(1L);
        question.setSlug("two-sum");
        question.setTitle("Two Sum");
        return question;
    }

    private SubmissionResult result(Long judgeCaseId, String verdict, String actualOutput) {
        SubmissionResult result = new SubmissionResult();
        result.setJudgeCaseId(judgeCaseId);
        result.setVerdict(verdict);
        result.setActualOutput(actualOutput);
        return result;
    }

    private JudgeCase judgeCase(Long id, String source, String input, String expected) {
        JudgeCase judgeCase = new JudgeCase();
        judgeCase.setId(id);
        judgeCase.setSource(source);
        judgeCase.setInputText(input);
        judgeCase.setExpectedOutput(expected);
        return judgeCase;
    }
}
