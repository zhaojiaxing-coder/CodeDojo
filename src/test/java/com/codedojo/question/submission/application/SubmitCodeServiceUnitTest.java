package com.codedojo.question.submission.application;

import com.codedojo.common.BizException;
import com.codedojo.common.ErrorCode;
import com.codedojo.judge.language.JavaLanguage;
import com.codedojo.judge.language.LanguageRegistry;
import com.codedojo.question.browse.application.QuestionLookupService;
import com.codedojo.question.model.entity.Question;
import com.codedojo.question.persistence.JudgeCaseMapper;
import com.codedojo.question.persistence.SubmissionMapper;
import com.codedojo.question.submission.model.entity.Submission;
import com.codedojo.question.submission.worker.JudgeTaskDispatcher;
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

class SubmitCodeServiceUnitTest {

    private final QuestionLookupService questionLookupService = mock(QuestionLookupService.class);
    private final SubmissionMapper submissionMapper = mock(SubmissionMapper.class);
    private final JudgeCaseMapper judgeCaseMapper = mock(JudgeCaseMapper.class);
    private final JudgeTaskDispatcher dispatcher = mock(JudgeTaskDispatcher.class);
    private SubmitCodeService service;

    @BeforeEach
    void setUp() {
        service = new SubmitCodeService(questionLookupService, submissionMapper, judgeCaseMapper,
                new LanguageRegistry(List.of(new JavaLanguage())), dispatcher);
    }

    @Test
    void rejectsSubmissionWhenConversionIsNotReady() {
        when(questionLookupService.requireQuestion("two-sum")).thenReturn(question("待修复"));

        assertThatThrownBy(() -> service.submit("two-sum", "code", 1L, "Java"))
                .isInstanceOf(BizException.class)
                .satisfies(e -> assertThat(((BizException) e).code).isEqualTo(ErrorCode.QUESTION_NOT_READY.code));
        verify(submissionMapper, never()).insert(any(Submission.class));
    }

    @Test
    void rejectsUnknownLanguageBeforePersisting() {
        when(questionLookupService.requireQuestion("two-sum")).thenReturn(question("ok"));
        when(judgeCaseMapper.selectCount(any())).thenReturn(1L);

        assertThatThrownBy(() -> service.submit("two-sum", "code", 1L, "Ruby"))
                .isInstanceOf(BizException.class)
                .satisfies(e -> assertThat(((BizException) e).code).isEqualTo(ErrorCode.INVALID_LANGUAGE.code));
        verify(submissionMapper, never()).insert(any(Submission.class));
    }

    @Test
    void rejectsSubmissionWithoutTrustedCases() {
        when(questionLookupService.requireQuestion("two-sum")).thenReturn(question("ok"));
        when(judgeCaseMapper.selectCount(any())).thenReturn(0L);

        assertThatThrownBy(() -> service.submit("two-sum", "code", 1L, "Java"))
                .isInstanceOf(BizException.class)
                .satisfies(e -> assertThat(((BizException) e).code).isEqualTo(ErrorCode.QUESTION_NOT_READY.code));
        verify(submissionMapper, never()).insert(any(Submission.class));
    }

    @Test
    void acceptsReadySubmissionAndDispatchesIt() {
        when(questionLookupService.requireQuestion("two-sum")).thenReturn(question("ok"));
        when(judgeCaseMapper.selectCount(any())).thenReturn(2L);

        service.submit("two-sum", "code", 1L, "Java");

        verify(submissionMapper).insert(any(Submission.class));
        verify(dispatcher).dispatch(any());
    }

    private Question question(String convertStatus) {
        Question question = new Question();
        question.setId(1L);
        question.setSlug("two-sum");
        question.setConvertStatus(convertStatus);
        return question;
    }
}
