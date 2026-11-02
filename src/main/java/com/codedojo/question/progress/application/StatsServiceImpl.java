package com.codedojo.question.progress.application;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.codedojo.question.persistence.QuestionMapper;
import com.codedojo.question.persistence.UserQuestionProgressMapper;
import com.codedojo.question.persistence.SubmissionMapper;
import com.codedojo.question.progress.model.dto.StatsVO;
import com.codedojo.question.model.entity.Question;
import com.codedojo.question.model.entity.UserQuestionProgress;
import com.codedojo.question.submission.model.entity.Submission;
import com.codedojo.question.model.enums.QuestionStatus;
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
    private final UserQuestionProgressMapper userQuestionProgressMapper;
    private final SubmissionMapper submissionMapper;
    private final Clock clock;

    public StatsServiceImpl(QuestionMapper questionMapper, UserQuestionProgressMapper userQuestionProgressMapper,
                            SubmissionMapper submissionMapper, Clock clock) {
        this.questionMapper = questionMapper;
        this.userQuestionProgressMapper = userQuestionProgressMapper;
        this.submissionMapper = submissionMapper;
        this.clock = clock;
    }

    @Override
    public StatsVO stats(Long userId) {
        // 未登录时 `eq("user_id", null)` 一条都匹配不上，会安静地回一份「全是 0」的统计，
        // 与「新账号还没做题」无法区分。统计属于归属类接口，入口必须有登录用户。
        SecurityUtil.requireLogin(userId);
        StatsVO stats = new StatsVO();
        stats.setTotalQuestions(questionMapper.selectCount(null));

        List<UserQuestionProgress> statuses = userQuestionProgressMapper.selectList(
                new QueryWrapper<UserQuestionProgress>().eq("user_id", userId));
        long solved = 0;
        long tried = 0;
        List<Long> solvedIds = new ArrayList<>();
        for (UserQuestionProgress userQuestionProgress : statuses) {
            if (QuestionStatus.SOLVED.value.equals(userQuestionProgress.getStatus())) {
                solved++;
                solvedIds.add(userQuestionProgress.getQuestionId());
            } else if (QuestionStatus.TRIED.value.equals(userQuestionProgress.getStatus())) {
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
        List<StatsVO.DayCountVO> days = new ArrayList<>();
        for (int i = 13; i >= 0; i--) {
            String date = today.minusDays(i).toString();
            days.add(new StatsVO.DayCountVO(date, byDay.getOrDefault(date, 0L)));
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
