package com.codedojo.service.plan.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.codedojo.mapper.QuestionMapper;
import com.codedojo.mapper.QuestionStatusMapper;
import com.codedojo.mapper.SubmissionMapper;
import com.codedojo.model.dto.plan.StatsDTO;
import com.codedojo.model.entity.question.Question;
import com.codedojo.model.entity.question.QuestionStatus;
import com.codedojo.model.entity.judge.Submission;
import com.codedojo.model.enums.QuestionStatusType;
import com.codedojo.security.SecurityUtil;
import com.codedojo.service.plan.StatsService;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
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

    public StatsServiceImpl(QuestionMapper questionMapper, QuestionStatusMapper questionStatusMapper,
                            SubmissionMapper submissionMapper) {
        this.questionMapper = questionMapper;
        this.questionStatusMapper = questionStatusMapper;
        this.submissionMapper = submissionMapper;
    }

    @Override
    public StatsDTO stats(Long userId) {
        // 未登录时 `eq("user_id", null)` 一条都匹配不上，会安静地回一份「全是 0」的统计，
        // 与「新账号还没做题」无法区分。统计属于归属类接口，入口必须有登录用户。
        SecurityUtil.requireLogin(userId);
        StatsDTO s = new StatsDTO();
        s.setTotalQuestions(questionMapper.selectCount(null));

        List<QuestionStatus> statuses = questionStatusMapper.selectList(
                new QueryWrapper<QuestionStatus>().eq("user_id", userId));
        long solved = 0;
        long tried = 0;
        List<Long> solvedIds = new ArrayList<>();
        for (QuestionStatus st : statuses) {
            if (QuestionStatusType.SOLVED.value.equals(st.getStatus())) {
                solved++;
                solvedIds.add(st.getQuestionId());
            } else if (QuestionStatusType.TRIED.value.equals(st.getStatus())) {
                tried++;
            }
        }
        s.setSolved(solved);
        s.setTried(tried);
        s.setTodo(Math.max(0, s.getTotalQuestions() - solved - tried));

        Map<Integer, Long> byDiff = new HashMap<>();
        if (!solvedIds.isEmpty()) {
            List<Question> qs = questionMapper.selectList(new QueryWrapper<Question>().in("id", solvedIds));
            for (Question q : qs) {
                if (q.getDifficulty() != null) {
                    byDiff.merge(q.getDifficulty(), 1L, Long::sum);
                }
            }
        }
        s.setSolvedByDifficulty(byDiff);

        s.setTotalSubmissions(submissionMapper.selectCount(
                new QueryWrapper<Submission>().eq("user_id", userId)));

        LocalDate today = LocalDate.now();
        List<Submission> subs = submissionMapper.selectList(new QueryWrapper<Submission>()
                .eq("user_id", userId).ge("created_at", today.minusDays(13).atStartOfDay()));
        Map<String, Long> byDay = new HashMap<>();
        for (Submission sub : subs) {
            if (sub.getCreatedAt() != null) {
                byDay.merge(sub.getCreatedAt().toLocalDate().toString(), 1L, Long::sum);
            }
        }
        List<StatsDTO.DayCount> days = new ArrayList<>();
        for (int i = 13; i >= 0; i--) {
            String d = today.minusDays(i).toString();
            days.add(new StatsDTO.DayCount(d, byDay.getOrDefault(d, 0L)));
        }
        s.setRecent14Days(days);

        Set<String> active = new HashSet<>(byDay.keySet());
        int streak = 0;
        LocalDate d = today;
        if (!active.contains(today.toString())) {
            d = today.minusDays(1);
        }
        while (active.contains(d.toString())) {
            streak++;
            d = d.minusDays(1);
        }
        s.setStreak(streak);

        return s;
    }
}
