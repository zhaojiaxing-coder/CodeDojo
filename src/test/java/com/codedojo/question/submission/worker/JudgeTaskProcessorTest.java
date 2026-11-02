package com.codedojo.question.submission.worker;

import com.codedojo.judge.JudgeInfrastructureException;
import com.codedojo.judge.engine.JudgeEngine;
import com.codedojo.judge.language.JavaLanguage;
import com.codedojo.judge.language.LanguageRegistry;
import com.codedojo.question.persistence.JudgeCaseMapper;
import com.codedojo.question.persistence.QuestionMapper;
import com.codedojo.question.persistence.SubmissionMapper;
import com.codedojo.question.submission.model.entity.Submission;
import com.codedojo.question.submission.lifecycle.SubmissionLifecycle;
import com.codedojo.question.model.entity.JudgeCase;
import com.codedojo.question.model.entity.Question;
import com.codedojo.question.submission.result.JudgeResultWriter;
import com.codedojo.question.browse.application.QuestionService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class JudgeTaskProcessorTest {
    private final JudgeEngine judgeEngine = mock(JudgeEngine.class);
    private final SubmissionMapper submissionMapper = mock(SubmissionMapper.class);
    private final JudgeCaseMapper judgeCaseMapper = mock(JudgeCaseMapper.class);
    private final QuestionMapper questionMapper = mock(QuestionMapper.class);
    private final QuestionService questionService = mock(QuestionService.class);
    private final JudgeResultWriter judgeResultWriter = mock(JudgeResultWriter.class);
    private final SubmissionLifecycle submissionLifecycle = mock(SubmissionLifecycle.class);
    private JudgeTaskProcessor processor;

    @BeforeEach
    void setUp() {
        processor = new JudgeTaskProcessor(judgeEngine, new LanguageRegistry(List.of(new JavaLanguage())),
                submissionMapper, judgeCaseMapper, questionMapper, questionService, judgeResultWriter,
                submissionLifecycle);
    }

    @Test
    void infrastructureFailureReleasesClaimAndPropagatesForRetry() {
        Submission submission = submission("queued");
        when(submissionMapper.selectById(1L)).thenReturn(submission);
        when(submissionLifecycle.claim(eq(1L), anyString(), any())).thenReturn(true);
        when(submissionLifecycle.release(eq(1L), anyString())).thenReturn(true);
        when(questionMapper.selectById(2L)).thenReturn(question());
        when(judgeCaseMapper.selectList(any())).thenReturn(List.of(testCase()));
        when(judgeEngine.judge(any(), any(), any()))
                .thenThrow(new JudgeInfrastructureException("runtime unavailable"));

        assertThatThrownBy(() -> processor.process(1L))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("judge task failed");

        // 一次 claim + 一次释放；任务保持 queued，Kafka/local 才能继续重试。
        verify(submissionLifecycle).claim(eq(1L), anyString(), any());
        verify(submissionLifecycle).release(eq(1L), anyString());
        verify(judgeResultWriter, never()).persist(any(), any(), any(), any());
    }

    @Test
    void liveLeaseCannotBeStolenByDuplicateMessage() {
        Submission submission = submission("running");
        submission.setLeaseUntil(LocalDateTime.now().plusMinutes(1));
        when(submissionMapper.selectById(1L)).thenReturn(submission);
        when(submissionLifecycle.claim(eq(1L), anyString(), any())).thenReturn(false);

        processor.process(1L);

        verify(judgeEngine, never()).judge(any(), any(), any());
    }

    private Submission submission(String status) {
        Submission submission = new Submission();
        submission.setId(1L);
        submission.setQuestionId(2L);
        submission.setLanguage("Java");
        submission.setCode("class Main {}");
        submission.setStatus(status);
        return submission;
    }

    private Question question() {
        Question question = new Question();
        question.setId(2L);
        question.setConvertStatus("ok");
        return question;
    }

    private JudgeCase testCase() {
        JudgeCase judgeCase = new JudgeCase();
        judgeCase.setId(3L);
        judgeCase.setInputText("1 2");
        judgeCase.setExpectedOutput("3");
        return judgeCase;
    }
}
