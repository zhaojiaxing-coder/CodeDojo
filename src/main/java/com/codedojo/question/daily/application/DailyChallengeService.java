package com.codedojo.question.daily.application;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.codedojo.common.BizException;
import com.codedojo.common.ErrorCode;
import com.codedojo.question.browse.application.QuestionSummaryAssembler;
import com.codedojo.question.daily.model.dto.DailyChallengeVO;
import com.codedojo.question.daily.model.dto.DailyHistoryItemVO;
import com.codedojo.question.judgecase.application.JudgeCaseService;
import com.codedojo.question.judgecase.domain.ReplayDecision;
import com.codedojo.question.mapper.JudgeCaseMapper;
import com.codedojo.question.mapper.QuestionMapper;
import com.codedojo.question.mapper.SubmissionMapper;
import com.codedojo.question.model.entity.JudgeCase;
import com.codedojo.question.model.entity.Question;
import com.codedojo.question.model.enums.QuestionStatus;
import com.codedojo.question.model.enums.Verdict;
import com.codedojo.question.submission.model.entity.Submission;
import com.codedojo.security.SecurityUtil;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 每日一题：按自然日从「可判题」题池里确定性地取一道题。
 *
 * <p>选题规则是 {@code floorMod(epochDay, poolSize)}，不用随机数：
 * <ul>
 *   <li>同一天内任何请求、任何实例给出同一个结果——随机数在多实例下会各说各话；</li>
 *   <li>跨天自动轮转，不需要「今日题目」表，也不需要定时任务；</li>
 *   <li>题池增删会让之后日期的下标整体平移，但每个日期在请求时算出的题是稳定的，
 *       不会出现「同一天两次刷新两道题」。</li>
 * </ul>
 *
 * <p>题池取「真能判题」的题目，条件与提交前置校验一致（可信用例 + 转换校验通过）。
 * 只按「存在用例」筛会放出提交时被拒的题：每日一题点进去提交不了，就成了每日一堵。
 * 这也是本类不自己写 SQL 的原因——条件一分散，早晚和 {@code SubmitCodeService} 漂移。
 */
@Service
public class DailyChallengeService {

    private static final int DEFAULT_RECENT_DAYS = 7;
    private static final int MAX_RECENT_DAYS = 30;
    private static final String ACCEPTED = Verdict.AC.name();

    private final JudgeCaseMapper judgeCaseMapper;
    private final QuestionMapper questionMapper;
    private final SubmissionMapper submissionMapper;
    private final QuestionSummaryAssembler questionSummaryAssembler;
    private final Clock clock;

    public DailyChallengeService(JudgeCaseMapper judgeCaseMapper, QuestionMapper questionMapper,
                                 SubmissionMapper submissionMapper, QuestionSummaryAssembler questionSummaryAssembler,
                                 Clock clock) {
        this.judgeCaseMapper = judgeCaseMapper;
        this.questionMapper = questionMapper;
        this.submissionMapper = submissionMapper;
        this.questionSummaryAssembler = questionSummaryAssembler;
        this.clock = clock;
    }

    public DailyChallengeVO today(Long userId, Integer days) {
        SecurityUtil.requireLogin(userId);
        int window = normalizeWindow(days);
        LocalDate today = LocalDate.now(clock);

        List<LocalDate> dates = new ArrayList<>(window);
        for (int offset = window - 1; offset >= 0; offset--) {
            dates.add(today.minusDays(offset));
        }

        Map<Long, Question> judgeable = judgeableQuestions();
        Map<LocalDate, Long> questionIdByDate = pickQuestionIds(dates, List.copyOf(judgeable.keySet()));
        // 只查窗口内出现过的题，不是整个题池：题池可能有几百道，IN 列表跟着题池长没有道理。
        Map<Long, List<Submission>> submissions =
                loadSubmissions(userId, questionIdByDate.values(), dates.get(0));

        DailyChallengeVO challenge = new DailyChallengeVO();
        challenge.setDate(today.toString());
        challenge.setStatus(QuestionStatus.TODO.value);

        Long todayQuestionId = questionIdByDate.get(today);
        Question todayQuestion = todayQuestionId == null ? null : judgeable.get(todayQuestionId);
        if (todayQuestion != null) {
            // 状态与收藏的叠加逻辑只写一份：复用列表投影，别在这里再查一遍 progress / favorite。
            challenge.setQuestion(questionSummaryAssembler.enrich(List.of(todayQuestion), userId).get(0));
            challenge.setStatus(challenge.getQuestion().getStatus());
        }

        List<DailyHistoryItemVO> recent = new ArrayList<>(dates.size());
        for (LocalDate date : dates) {
            Long questionId = questionIdByDate.get(date);
            Question question = questionId == null ? null : judgeable.get(questionId);
            if (question == null) {
                continue;
            }
            DayStats stats = summarize(submissions.getOrDefault(questionId, List.of()), date);
            recent.add(new DailyHistoryItemVO(date.toString(), question.getSlug(), question.getTitle(),
                    question.getDifficulty(), stats.solved(), stats.attempts()));
            if (date.equals(today)) {
                challenge.setSolvedToday(stats.solved());
                challenge.setAttemptsToday(stats.attempts());
            }
        }
        challenge.setRecent(recent);
        return challenge;
    }

    private int normalizeWindow(Integer days) {
        if (days == null) {
            return DEFAULT_RECENT_DAYS;
        }
        if (days < 1 || days > MAX_RECENT_DAYS) {
            throw new BizException(ErrorCode.INVALID_PARAM,
                    "days 取值范围为 1~" + MAX_RECENT_DAYS);
        }
        return days;
    }

    /**
     * 可判题的题目，按 id 升序。
     *
     * <p>顺序必须确定：选题是「按下标取」，同一份数据下不同实例算出同一题靠的就是这个顺序。
     * 用 {@link LinkedHashMap} 把顺序固定下来，而不是依赖 {@code selectBatchIds} 的返回顺序
     * （它不保证顺序，换个驱动或索引就可能变）。
     */
    private Map<Long, Question> judgeableQuestions() {
        List<JudgeCase> trusted = judgeCaseMapper.selectList(
                JudgeCaseService.trustedCases().select("DISTINCT question_id").orderByAsc("question_id"));
        if (trusted.isEmpty()) {
            return Map.of();
        }
        List<Long> ids = trusted.stream().map(JudgeCase::getQuestionId).toList();
        Map<Long, Question> loaded = new HashMap<>();
        for (Question question : questionMapper.selectBatchIds(ids)) {
            loaded.put(question.getId(), question);
        }
        Map<Long, Question> ordered = new LinkedHashMap<>();
        for (Long id : ids) {
            Question question = loaded.get(id);
            if (question != null && ReplayDecision.CONVERT_OK.equals(question.getConvertStatus())) {
                ordered.put(id, question);
            }
        }
        return ordered;
    }

    private Map<LocalDate, Long> pickQuestionIds(List<LocalDate> dates, List<Long> pool) {
        if (pool.isEmpty()) {
            return Map.of();
        }
        Map<LocalDate, Long> picked = new HashMap<>();
        for (LocalDate date : dates) {
            int index = (int) Math.floorMod(date.toEpochDay(), (long) pool.size());
            picked.put(date, pool.get(index));
        }
        return picked;
    }

    private Map<Long, List<Submission>> loadSubmissions(Long userId, Collection<Long> questionIds,
                                                        LocalDate from) {
        if (questionIds.isEmpty()) {
            return Map.of();
        }
        // 一次取整个窗口的提交再按题目分组：窗口内题目数很少（<=30），逐日逐题查会放大成几十次往返。
        List<Submission> submissions = submissionMapper.selectList(new QueryWrapper<Submission>()
                .eq("user_id", userId)
                .in("question_id", questionIds)
                .ge("created_at", from.atStartOfDay()));
        Map<Long, List<Submission>> byQuestion = new HashMap<>();
        for (Submission submission : submissions) {
            byQuestion.computeIfAbsent(submission.getQuestionId(), ignored -> new ArrayList<>()).add(submission);
        }
        return byQuestion;
    }

    /**
     * 同一天可能同时出现在窗口里的多个日期上（题池小于窗口时），所以必须按日期过滤，
     * 不能把该题的全部提交都算到每一天。
     *
     * <p>提交次数与 {@code StatsService} 的打卡口径一致：不论判定结果都算一次，
     * 因为这里回答的是「今天动手了没有」，不是「今天对了几次」。
     */
    private DayStats summarize(List<Submission> submissions, LocalDate date) {
        long attempts = 0;
        boolean solved = false;
        for (Submission submission : submissions) {
            if (submission.getCreatedAt() == null || !submission.getCreatedAt().toLocalDate().equals(date)) {
                continue;
            }
            attempts++;
            if (ACCEPTED.equals(submission.getVerdict())) {
                solved = true;
            }
        }
        return new DayStats(solved, attempts);
    }

    private record DayStats(boolean solved, long attempts) {
    }
}
