package com.codedojo.question.support;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.codedojo.question.mapper.UserQuestionProgressMapper;
import com.codedojo.question.model.entity.UserQuestionProgress;
import com.codedojo.question.model.enums.QuestionStatus;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 做题状态的唯一读取口径：单题与批量共用同一条查询、同一个 TODO 兜底规则。
 * 写路径在 submission/result/JudgeResultWriter，聚合口径（solved/tried 计数）在 progress/StatsServiceImpl——
 * 两者语义不同，不要合并到这里。
 */
@Service
public class UserProgressLookup {

    private final UserQuestionProgressMapper userQuestionProgressMapper;

    public UserProgressLookup(UserQuestionProgressMapper userQuestionProgressMapper) {
        this.userQuestionProgressMapper = userQuestionProgressMapper;
    }

    /** 单题状态；未登录或无记录时按 TODO。 */
    public String statusOf(Long questionId, Long userId) {
        return statusByQuestion(List.of(questionId), userId)
                .getOrDefault(questionId, QuestionStatus.TODO.value);
    }

    /** 批量状态映射；未登录或无目标题目时空表，状态列缺失按 TODO，同题多行取先到的。 */
    public Map<Long, String> statusByQuestion(List<Long> questionIds, Long userId) {
        if (userId == null || questionIds.isEmpty()) {
            return Map.of();
        }
        List<UserQuestionProgress> statuses = userQuestionProgressMapper.selectList(
                new QueryWrapper<UserQuestionProgress>().eq("user_id", userId).in("question_id", questionIds));
        return statuses.stream().collect(Collectors.toMap(
                UserQuestionProgress::getQuestionId,
                userQuestionProgress -> userQuestionProgress.getStatus() == null
                        ? QuestionStatus.TODO.value
                        : userQuestionProgress.getStatus(),
                (first, ignored) -> first));
    }
}
