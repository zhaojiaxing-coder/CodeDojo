package com.codedojo.question.judgecase.application;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.codedojo.question.judgecase.model.dto.AdminCaseVO;
import com.codedojo.question.mapper.JudgeCaseMapper;
import com.codedojo.question.mapper.QuestionMapper;
import com.codedojo.question.model.entity.JudgeCase;
import com.codedojo.question.model.entity.Question;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/** 管理端用例队列：一次查出全部待审核用例并批量带上题目信息。 */
@Service
@RequiredArgsConstructor
public class AdminCaseService {

    private final JudgeCaseMapper judgeCaseMapper;
    private final QuestionMapper questionMapper;

    /** 待审核（confidence=pending）用例，按提交时间顺序。 */
    public List<AdminCaseVO> listPending() {
        List<JudgeCase> cases = judgeCaseMapper.selectList(
                new QueryWrapper<JudgeCase>()
                        .eq("confidence", JudgeCaseService.CONFIDENCE_PENDING)
                        .orderByAsc("id"));
        if (cases.isEmpty()) {
            return List.of();
        }
        List<Long> questionIds = cases.stream().map(JudgeCase::getQuestionId).distinct().toList();
        Map<Long, Question> questions = questionMapper.selectBatchIds(questionIds).stream()
                .collect(Collectors.toMap(Question::getId, Function.identity()));
        return cases.stream().map(c -> {
            Question q = questions.get(c.getQuestionId());
            AdminCaseVO vo = new AdminCaseVO();
            vo.setId(c.getId());
            vo.setSlug(q == null ? "" : q.getSlug());
            vo.setQuestionTitle(q == null ? "题目已删除" : q.getTitle());
            vo.setInputText(c.getInputText());
            vo.setExpectedOutput(c.getExpectedOutput());
            vo.setSource(c.getSource());
            vo.setConfidence(c.getConfidence());
            vo.setEnabled(c.getEnabled());
            return vo;
        }).toList();
    }
}
