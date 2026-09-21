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
import com.codedojo.model.entity.judge.SubmissionResult;
import com.codedojo.model.entity.question.JudgeCase;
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

    /**
     * 非官方用例（AI 共识 / 人工审核）的内容照常下发给提交者，只多一个来源标记。
     *
     * <p>这条断言原来断言的是反面（「隐藏用例的输入不能下发」）。翻转它是一次**规则变更**，
     * 不是放宽断言：非官方用例的内容现在必须原样出现，且 {@code source} 必须带出来——
     * 前端靠它决定要不要打徽章，少一个字段界面就会把 AI 补充用例冒充成题目自带的示例。
     */
    @Test
    void nonOfficialCaseContentIsSentWithItsSource() {
        Submission s = new Submission();
        s.setId(7L);
        s.setUserId(42L);
        s.setQuestionId(1L);
        s.setStatus("done");
        when(submissionMapper.selectById(7L)).thenReturn(s);
        Question q = new Question();
        q.setId(1L);
        q.setSlug("two-sum");
        when(questionMapper.selectById(1L)).thenReturn(q);

        SubmissionResult passed = new SubmissionResult();
        passed.setJudgeCaseId(101L);
        passed.setVerdict("AC");
        SubmissionResult failed = new SubmissionResult();
        failed.setJudgeCaseId(102L);
        failed.setVerdict("WA");
        failed.setActualOutput("107");
        when(submissionResultMapper.selectList(any())).thenReturn(List.of(passed, failed));

        JudgeCase officialCase = new JudgeCase();
        officialCase.setId(101L);
        officialCase.setInputText("1 2");
        officialCase.setExpectedOutput("3");
        officialCase.setSource("official");
        JudgeCase aiCase = new JudgeCase();
        aiCase.setId(102L);
        aiCase.setInputText("9 99");
        aiCase.setExpectedOutput("108");
        aiCase.setSource("ai");
        aiCase.setConfidence("consensus");
        when(judgeCaseMapper.selectList(any())).thenReturn(List.of(officialCase, aiCase));

        SubmissionVO vo = service.getSubmission(7L, 42L);

        assertThat(vo.getResults()).hasSize(2);
        assertThat(vo.getResults().get(0).getSource()).isEqualTo("official");
        assertThat(vo.getResults().get(0).getInput()).isEqualTo("1 2");
        assertThat(vo.getResults().get(0).getExpected()).isEqualTo("3");

        assertThat(vo.getResults().get(1).getSource())
                .as("非官方用例必须带出来源，前端靠它决定是否打徽章").isEqualTo("ai");
        assertThat(vo.getResults().get(1).getInput())
                .as("非官方用例的输入现在照常下发").isEqualTo("9 99");
        assertThat(vo.getResults().get(1).getExpected())
                .as("非官方用例的期望输出现在照常下发").isEqualTo("108");
        assertThat(vo.getResults().get(1).getVerdict()).isEqualTo("WA");
        assertThat(vo.getResults().get(1).getActualOutput()).isEqualTo("107");
        assertThat(vo.getFailedCase()).isNotNull();
    }

    /**
     * 用例被删除后留下的历史明细：来源查不到，三个字段都留 null。
     *
     * <p>它与「这条用例的输入本身就是空串」是两件事——前者是标不出来源，后者是空输入。
     * 前端按 null 渲染占位符，所以后端不能在这里塞空串。
     */
    @Test
    void deletedCaseLeavesNullsInsteadOfEmptyStrings() {
        Submission s = new Submission();
        s.setId(8L);
        s.setUserId(42L);
        s.setQuestionId(1L);
        s.setStatus("done");
        when(submissionMapper.selectById(8L)).thenReturn(s);
        Question q = new Question();
        q.setId(1L);
        q.setSlug("two-sum");
        when(questionMapper.selectById(1L)).thenReturn(q);

        SubmissionResult orphan = new SubmissionResult();
        orphan.setJudgeCaseId(102L);
        orphan.setVerdict("WA");
        orphan.setActualOutput("107");
        when(submissionResultMapper.selectList(any())).thenReturn(List.of(orphan));
        when(judgeCaseMapper.selectList(any())).thenReturn(List.of());

        SubmissionVO vo = service.getSubmission(8L, 42L);

        assertThat(vo.getResults()).hasSize(1);
        assertThat(vo.getResults().get(0).getSource()).isNull();
        assertThat(vo.getResults().get(0).getInput()).isNull();
        assertThat(vo.getResults().get(0).getExpected()).isNull();
        assertThat(vo.getResults().get(0).getActualOutput()).isEqualTo("107");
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
