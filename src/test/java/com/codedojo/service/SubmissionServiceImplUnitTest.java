package com.codedojo.service;

import com.codedojo.common.BizException;
import com.codedojo.common.ErrorCode;
import com.codedojo.judge.engine.JudgeEngine;
import com.codedojo.judge.JudgeTaskDispatcher;
import com.codedojo.judge.language.JavaLanguage;
import com.codedojo.judge.language.LanguageRegistry;
import com.codedojo.judge.model.RunReport;
import com.codedojo.mapper.JudgeCaseMapper;
import com.codedojo.mapper.QuestionMapper;
import com.codedojo.mapper.SubmissionMapper;
import com.codedojo.mapper.SubmissionResultMapper;
import com.codedojo.model.dto.judge.SubmissionVO;
import com.codedojo.model.entity.judge.Submission;
import com.codedojo.model.entity.question.Question;
import com.codedojo.service.judge.impl.SubmissionServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 纯 Mockito 单测（不依赖 Spring/MySQL）：
 * 提交守卫（转换状态/语言/可信用例）、提交归属校验。
 */
class SubmissionServiceImplUnitTest {

    private QuestionMapper questionMapper;
    private SubmissionMapper submissionMapper;
    private SubmissionResultMapper submissionResultMapper;
    private JudgeCaseMapper judgeCaseMapper;
    private JudgeTaskDispatcher judgeTaskDispatcher;
    private JudgeEngine judgeEngine;
    private SubmissionServiceImpl service;

    @BeforeEach
    void setUp() {
        questionMapper = mock(QuestionMapper.class);
        submissionMapper = mock(SubmissionMapper.class);
        submissionResultMapper = mock(SubmissionResultMapper.class);
        judgeCaseMapper = mock(JudgeCaseMapper.class);
        judgeEngine = mock(JudgeEngine.class);
        judgeTaskDispatcher = mock(JudgeTaskDispatcher.class);
        LanguageRegistry registry = new LanguageRegistry(List.of(new JavaLanguage()));
        service = new SubmissionServiceImpl(questionMapper, submissionMapper, submissionResultMapper,
                judgeCaseMapper, judgeEngine, registry, judgeTaskDispatcher);
    }

    private void stubQuestion(String convertStatus) {
        Question q = new Question();
        q.setId(1L);
        q.setSlug("two-sum");
        q.setConvertStatus(convertStatus);
        when(questionMapper.selectOne(any())).thenReturn(q);
    }

    @Test
    void submitRejectedWhenConversionNotOk() {
        stubQuestion("待修复");

        assertThatThrownBy(() -> service.submit("two-sum", "code", 1L, "Java"))
                .isInstanceOf(BizException.class)
                .satisfies(e -> assertThat(((BizException) e).code).isEqualTo(ErrorCode.QUESTION_NOT_READY.code));
        verify(submissionMapper, never()).insert((Submission) any());
        verify(judgeTaskDispatcher, never()).dispatch(any());
    }

    @Test
    void submitRejectedForUnknownLanguage() {
        stubQuestion("ok");
        when(judgeCaseMapper.selectCount(any())).thenReturn(1L);

        assertThatThrownBy(() -> service.submit("two-sum", "code", 1L, "Ruby"))
                .isInstanceOf(BizException.class)
                .satisfies(e -> assertThat(((BizException) e).code).isEqualTo(ErrorCode.INVALID_LANGUAGE.code));
        verify(submissionMapper, never()).insert((Submission) any());
    }

    @Test
    void submitRejectedWhenNoTrustedCases() {
        stubQuestion("ok");
        when(judgeCaseMapper.selectCount(any())).thenReturn(0L);

        assertThatThrownBy(() -> service.submit("two-sum", "code", 1L, "Java"))
                .isInstanceOf(BizException.class)
                .satisfies(e -> assertThat(((BizException) e).code).isEqualTo(ErrorCode.QUESTION_NOT_READY.code));
        verify(submissionMapper, never()).insert((Submission) any());
    }

    @Test
    void submitAcceptedWhenReady() {
        stubQuestion("ok");
        when(judgeCaseMapper.selectCount(any())).thenReturn(2L);

        service.submit("two-sum", "code", 1L, "Java");

        verify(submissionMapper).insert((Submission) any());
        verify(judgeTaskDispatcher).dispatch(any());
    }

    @Test
    void getSubmissionRejectedForAnotherUser() {
        Submission s = new Submission();
        s.setId(5L);
        s.setUserId(2L);
        s.setQuestionId(1L);
        s.setCode("secret");
        when(submissionMapper.selectById(5L)).thenReturn(s);

        assertThatThrownBy(() -> service.getSubmission(5L, 1L))
                .isInstanceOf(BizException.class)
                .satisfies(e -> assertThat(((BizException) e).code).isEqualTo(ErrorCode.SUBMISSION_NOT_FOUND.code));
    }

    @Test
    void getSubmissionReturnsOwnCode() {
        Submission s = new Submission();
        s.setId(5L);
        s.setUserId(1L);
        s.setQuestionId(1L);
        s.setCode("secret");
        s.setPassedCount(1);
        s.setTotalCount(3);
        when(submissionMapper.selectById(5L)).thenReturn(s);
        Question q = new Question();
        q.setId(1L);
        q.setSlug("two-sum");
        when(questionMapper.selectById(1L)).thenReturn(q);
        when(submissionResultMapper.selectList(any())).thenReturn(List.of());

        SubmissionVO vo = service.getSubmission(5L, 1L);

        assertThat(vo.getCode()).isEqualTo("secret");
        // 统计只认落库值：不再拿明细行数重算——提前退出时明细少于用例数，
        // 重算会让接口的 totalCount 与落库值对不上（同一次提交两个数）
        assertThat(vo.getPassedCount()).isEqualTo(1);
        assertThat(vo.getTotalCount()).isEqualTo(3);
    }

    @Test
    void listSubmissionsDoesNotExposeCode() {
        Submission s = new Submission();
        s.setId(6L);
        s.setUserId(1L);
        s.setQuestionId(1L);
        s.setCode("secret");
        when(questionMapper.selectOne(any())).thenReturn(questionWithSlug("two-sum"));
        when(submissionMapper.selectList(any())).thenReturn(List.of(s));

        var vos = service.listSubmissions("two-sum", 1L);

        assertThat(vos).hasSize(1);
        assertThat(vos.get(0).getCode()).isNull();
    }

    @Test
    void runRejectsUnknownModeInsteadOfSilentlyUsingSingleInput() {
        assertThatThrownBy(() -> service.run("two-sum", "code", "1 2", "Java", "unknown"))
                .isInstanceOf(BizException.class)
                .satisfies(e -> assertThat(((BizException) e).code).isEqualTo(ErrorCode.INVALID_PARAM.code));
        verify(judgeEngine, never()).run(any(), any(), any());
    }

    @Test
    void runExposesPlatformFailureInFailureReason() {
        stubQuestion("ok");
        when(judgeEngine.run(any(), any(), any()))
                .thenReturn(RunReport.failure(com.codedojo.model.enums.FailureReason.SYSTEM_ERROR,
                        "runtime unavailable"));

        var result = service.run("two-sum", "code", "1 2", "Java", "single");

        assertThat(result.getVerdict()).isNull();
        assertThat(result.getFailureReason()).isEqualTo("SYSTEM_ERROR");
    }

    private static Question questionWithSlug(String slug) {
        Question q = new Question();
        q.setId(1L);
        q.setSlug(slug);
        return q;
    }
}
