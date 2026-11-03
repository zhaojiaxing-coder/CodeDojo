package com.codedojo.question.daily.application;

import com.codedojo.common.BizException;
import com.codedojo.common.ErrorCode;
import com.codedojo.question.browse.application.QuestionSummaryAssembler;
import com.codedojo.question.browse.model.dto.QuestionSummaryVO;
import com.codedojo.question.daily.model.dto.DailyChallengeVO;
import com.codedojo.question.daily.model.dto.DailyHistoryItemVO;
import com.codedojo.question.mapper.JudgeCaseMapper;
import com.codedojo.question.mapper.QuestionMapper;
import com.codedojo.question.mapper.SubmissionMapper;
import com.codedojo.question.model.entity.JudgeCase;
import com.codedojo.question.model.entity.Question;
import com.codedojo.question.model.enums.QuestionStatus;
import com.codedojo.question.submission.model.entity.Submission;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DailyChallengeServiceUnitTest {

    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    /** 固定时钟：选题按 epochDay 取模，用真实时钟写不出可断言的用例。 */
    private static final Clock CLOCK =
            Clock.fixed(Instant.parse("2026-11-03T02:00:00Z"), ZONE);
    private static final LocalDate TODAY = LocalDate.of(2026, 11, 3);

    private final JudgeCaseMapper judgeCaseMapper = mock(JudgeCaseMapper.class);
    private final QuestionMapper questionMapper = mock(QuestionMapper.class);
    private final SubmissionMapper submissionMapper = mock(SubmissionMapper.class);
    private final QuestionSummaryAssembler questionSummaryAssembler = mock(QuestionSummaryAssembler.class);
    private DailyChallengeService service;

    @BeforeEach
    void setUp() {
        service = new DailyChallengeService(judgeCaseMapper, questionMapper,
                submissionMapper, questionSummaryAssembler, CLOCK);
        when(questionSummaryAssembler.enrich(any(), any())).thenAnswer(invocation -> {
            List<Question> questions = invocation.getArgument(0);
            return questions.stream().map(this::summary).toList();
        });
    }

    @Test
    void sameDayAlwaysPicksTheSameQuestion() {
        givenPool(question(11L, "q11"), question(12L, "q12"), question(13L, "q13"));

        String first = service.today(1L, null).getQuestion().getSlug();
        String second = service.today(1L, null).getQuestion().getSlug();

        assertThat(first).isEqualTo(second);
    }

    @Test
    void windowRotatesThroughThePoolInsteadOfRepeatingOneQuestion() {
        givenPool(question(11L, "q11"), question(12L, "q12"), question(13L, "q13"));

        List<DailyHistoryItemVO> recent = service.today(1L, null).getRecent();

        assertThat(recent).hasSize(7);
        assertThat(recent.get(6).getDate()).isEqualTo(TODAY.toString());
        // 7 天窗口覆盖整个 3 道题的池，且相邻两天不是同一题（池大于 1 时不该连出）。
        assertThat(recent.stream().map(DailyHistoryItemVO::getSlug).distinct())
                .containsExactlyInAnyOrder("q11", "q12", "q13");
        for (int i = 1; i < recent.size(); i++) {
            assertThat(recent.get(i).getSlug()).isNotEqualTo(recent.get(i - 1).getSlug());
        }
    }

    @Test
    void singleQuestionPoolRepeatsWithoutFailing() {
        givenPool(question(11L, "q11"));

        DailyChallengeVO challenge = service.today(1L, null);

        assertThat(challenge.getQuestion().getSlug()).isEqualTo("q11");
        assertThat(challenge.getRecent()).hasSize(7);
    }

    @Test
    void emptyPoolYieldsNoQuestionInsteadOfThrowing() {
        when(judgeCaseMapper.selectList(any())).thenReturn(List.of());

        DailyChallengeVO challenge = service.today(1L, null);

        assertThat(challenge.getQuestion()).isNull();
        assertThat(challenge.getStatus()).isEqualTo(QuestionStatus.TODO.value);
        assertThat(challenge.getRecent()).isEmpty();
        assertThat(challenge.getDate()).isEqualTo(TODAY.toString());
        // 题池为空时连题目查询都不该发出去。
        verify(questionMapper, never()).selectBatchIds(any());
    }

    @Test
    void questionsFailingConvertCheckAreKeptOutOfThePool() {
        Question ready = question(11L, "q11");
        Question broken = question(12L, "q12");
        broken.setConvertStatus("待修复");
        givenPool(ready, broken);

        DailyChallengeVO challenge = service.today(1L, null);

        // 池子里只剩一道能判题的题，于是每一天都只能是它；被引用的「待修复」题绝不出现。
        assertThat(challenge.getQuestion().getSlug()).isEqualTo("q11");
        assertThat(challenge.getRecent()).allSatisfy(item -> assertThat(item.getSlug()).isEqualTo("q11"));
    }

    @Test
    void todayAttemptsAndSolvedComeFromTodaysSubmissionsOnly() {
        givenPool(question(11L, "q11"));
        when(submissionMapper.selectList(any())).thenReturn(List.of(
                submission(11L, "WA", TODAY.minusDays(1).atTime(9, 0)),
                submission(11L, "WA", TODAY.atTime(9, 0)),
                submission(11L, "AC", TODAY.atTime(10, 0))));

        DailyChallengeVO challenge = service.today(1L, null);

        assertThat(challenge.isSolvedToday()).isTrue();
        assertThat(challenge.getAttemptsToday()).isEqualTo(2L);
        // 昨天的提交只算在昨天的条目上，不能累加到今天。
        assertThat(challenge.getRecent().get(5).getAttempts()).isEqualTo(1L);
        assertThat(challenge.getRecent().get(6).getAttempts()).isEqualTo(2L);
    }

    @Test
    void windowAboveLimitIsRejected() {
        assertThatThrownBy(() -> service.today(1L, 31))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("days")
                .satisfies(error -> assertThat(((BizException) error).code)
                        .isEqualTo(ErrorCode.INVALID_PARAM.code));
    }

    @Test
    void anonymousCallerIsRejectedBeforeTouchingTheDatabase() {
        assertThatThrownBy(() -> service.today(null, null))
                .isInstanceOf(BizException.class)
                .satisfies(error -> assertThat(((BizException) error).code)
                        .isEqualTo(ErrorCode.UNAUTHORIZED.code));
        verify(judgeCaseMapper, never()).selectList(any());
    }

    private void givenPool(Question... questions) {
        List<JudgeCase> cases = Arrays.stream(questions)
                .map(question -> {
                    JudgeCase judgeCase = new JudgeCase();
                    judgeCase.setQuestionId(question.getId());
                    return judgeCase;
                })
                .toList();
        when(judgeCaseMapper.selectList(any())).thenReturn(cases);
        when(questionMapper.selectBatchIds(any())).thenReturn(List.of(questions));
        when(submissionMapper.selectList(any())).thenReturn(List.of());
    }

    private Question question(Long id, String slug) {
        Question question = new Question();
        question.setId(id);
        question.setSlug(slug);
        question.setTitle(slug + " 标题");
        question.setDifficulty(2);
        question.setConvertStatus("ok");
        return question;
    }

    private QuestionSummaryVO summary(Question question) {
        QuestionSummaryVO summary = new QuestionSummaryVO();
        summary.setId(question.getId());
        summary.setFrontendId(String.valueOf(question.getId()));
        summary.setSlug(question.getSlug());
        summary.setTitle(question.getTitle());
        summary.setDifficulty(question.getDifficulty());
        summary.setStatus(QuestionStatus.TODO.value);
        return summary;
    }

    private Submission submission(Long questionId, String verdict, LocalDateTime createdAt) {
        Submission submission = new Submission();
        submission.setQuestionId(questionId);
        submission.setVerdict(verdict);
        submission.setCreatedAt(createdAt);
        return submission;
    }
}
