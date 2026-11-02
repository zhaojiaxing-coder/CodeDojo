package com.codedojo.question.submission.application;

import com.codedojo.common.BizException;
import com.codedojo.common.ErrorCode;
import com.codedojo.judge.engine.JudgeEngine;
import com.codedojo.judge.language.JavaLanguage;
import com.codedojo.judge.language.LanguageRegistry;
import com.codedojo.judge.model.RunReport;
import com.codedojo.question.browse.application.QuestionLookupService;
import com.codedojo.question.model.entity.Question;
import com.codedojo.question.model.enums.FailureReason;
import com.codedojo.question.persistence.JudgeCaseMapper;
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

class RunCodeServiceUnitTest {

    private final QuestionLookupService questionLookupService = mock(QuestionLookupService.class);
    private final JudgeCaseMapper judgeCaseMapper = mock(JudgeCaseMapper.class);
    private final JudgeEngine judgeEngine = mock(JudgeEngine.class);
    private RunCodeService service;

    @BeforeEach
    void setUp() {
        service = new RunCodeService(questionLookupService, judgeCaseMapper, judgeEngine,
                new LanguageRegistry(List.of(new JavaLanguage())));
    }

    @Test
    void rejectsUnknownModeInsteadOfSilentlyUsingSingleInput() {
        assertThatThrownBy(() -> service.run("two-sum", "code", "1 2", "Java", "unknown"))
                .isInstanceOf(BizException.class)
                .satisfies(e -> assertThat(((BizException) e).code).isEqualTo(ErrorCode.INVALID_PARAM.code));
        verify(judgeEngine, never()).run(any(), any(), any());
    }

    @Test
    void exposesPlatformFailureInFailureReason() {
        when(questionLookupService.requireQuestion("two-sum")).thenReturn(question());
        when(judgeEngine.run(any(), any(), any()))
                .thenReturn(RunReport.failure(FailureReason.SYSTEM_ERROR, "runtime unavailable"));

        var result = service.run("two-sum", "code", "1 2", "Java", "single");

        assertThat(result.getVerdict()).isNull();
        assertThat(result.getFailureReason()).isEqualTo("SYSTEM_ERROR");
    }

    @Test
    void officialModeWithoutPublicCasesReturnsPlatformFailure() {
        when(questionLookupService.requireQuestion("two-sum")).thenReturn(question());
        when(judgeCaseMapper.selectList(any())).thenReturn(List.of());

        var result = service.run("two-sum", "code", null, "Java", "official");

        assertThat(result.getFailureReason()).isEqualTo(FailureReason.NO_TEST_CASE.name());
        assertThat(result.getCases()).isEmpty();
        verify(judgeEngine, never()).judge(any(), any(), any());
    }

    private Question question() {
        Question question = new Question();
        question.setId(1L);
        question.setSlug("two-sum");
        question.setConvertStatus("ok");
        return question;
    }
}
