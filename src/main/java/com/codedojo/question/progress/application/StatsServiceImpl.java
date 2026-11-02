package com.codedojo.question.progress.application;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.codedojo.question.persistence.QuestionMapper;
import com.codedojo.question.persistence.QuestionStatusMapper;
import com.codedojo.question.persistence.SubmissionMapper;
import com.codedojo.question.progress.model.dto.StatsDTO;
import com.codedojo.question.model.entity.Question;
import com.codedojo.question.model.entity.QuestionStatus;
import com.codedojo.question.submission.model.entity.Submission;
import com.codedojo.question.model.enums.QuestionStatusType;
import com.codedojo.security.SecurityUtil;
import com.codedojo.question.progress.application.StatsService;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.Clock;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class StatsServiceImpl implements StatsService {

    private final QuestionMapper questionMapper;
    private final QuestionStatusMapper questionStatusMapper;
    private final SubmissionMapper submissionMapper;
    private final Clock clock;

    public StatsServiceImpl(QuestionMapper questionMapper, QuestionStatusMapper questionStatusMapper,
                            SubmissionMapper submissionMapper, Clock clock) {
        this.questionMapper = questionMapper;
        this.questionStatusMapper = questionStatusMapper;
        this.submissionMapper = submissionMapper;
        this.clock = clock;
    }

    @Override
    public StatsDTO stats(Long userId) {
        // 未登录时 `eq("user_id", null)` 一条都匹配不上，会安静地回一份「全是 0」的统计，
        // 与「新账号还没做题」无法区分。统计属于归属类接口，入口必须有登录用户。
        SecurityUtil.requireLogin(userId);
        StatsDTO stats = new StatsDTO();
        stats.setTotalQuestions(questionMapper.selectCount(null));

        List<QuestionStatus> statuses = questionStatusMapper.selectList(
                new QueryWrapper<QuestionStatus>().eq("user_id", userId));
        long solved = 0;
        long tried = 0;
        List<Long> solvedIds = new ArrayList<>();
        for (QuestionStatus questionStatus : statuses) {
            if (QuestionStatusType.SOLVED.value.equals(questionStatus.getStatus())) {
                solved++;
                solvedIds.add(questionStatus.getQuestionId());
            } else if (QuestionStatusType.TRIED.value.equals(questionStatus.getStatus())) {
                tried++;
            }
        }
        stats.setSolved(solved);
        stats.setTried(tried);
        stats.setTodo(Math.max(0, stats.getTotalQuestions() - solved - tried));

        Map<Integer, Long> byDiff = new HashMap<>();
        if (!solvedIds.isEmpty()) {
            List<Question> questions = questionMapper.selectList(new QueryWrapper<Question>().in("id", solvedIds));
            for (Question question : questions) {
                if (question.getDifficulty() != null) {
                    byDiff.merge(question.getDifficulty(), 1L, Long::sum);
                }
            }
        }
        stats.setSolvedByDifficulty(byDiff);

        stats.setTotalSubmissions(submissionMapper.selectCount(
                new QueryWrapper<Submission>().eq("user_id", userId)));

        LocalDate today = LocalDate.now(clock);
        List<Submission> submissions = submissionMapper.selectList(new QueryWrapper<Submission>()
                .eq("user_id", userId).ge("created_at", today.minusDays(13).atStartOfDay()));
        Map<String, Long> byDay = new HashMap<>();
        for (Submission submission : submissions) {
            if (submission.getCreatedAt() != null) {
                byDay.merge(submission.getCreatedAt().toLocalDate().toString(), 1L, Long::sum);
            }
        }
        List<StatsDTO.DayCount> days = new ArrayList<>();
        for (int i = 13; i >= 0; i--) {
            String date = today.minusDays(i).toString();
            days.add(new StatsDTO.DayCount(date, byDay.getOrDefault(date, 0L)));
        }
        stats.setRecent14Days(days);

        Set<String> active = new HashSet<>(byDay.keySet());
        int streak = 0;
        LocalDate cursor = today;
        if (!active.contains(today.toString())) {
            cursor = today.minusDays(1);
        }
        while (active.contains(cursor.toString())) {
            streak++;
            cursor = cursor.minusDays(1);
        }
        stats.setStreak(streak);

        return stats;
    }
}
