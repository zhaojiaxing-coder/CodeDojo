package com.codedojo.question.judgecase.application;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.codedojo.common.model.PageResult;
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

/** 管理端用例队列：分页查出待审核用例并批量带上题目信息。 */
@Service
@RequiredArgsConstructor
public class AdminCaseService {

    private static final int MAX_PAGE_SIZE = 100;

    private final JudgeCaseMapper judgeCaseMapper;
    private final QuestionMapper questionMapper;

    /**
     * 待审核（confidence=pending）用例，按提交时间顺序。
     *
     * <p>必须分页：任意登录用户都能投稿候选用例，队列会随使用量增长；
     * 一次拉全量在投稿量上来后既撑大响应，也让管理端页面变慢。
     */
    public PageResult<AdminCaseVO> listPending(int page, int size) {
        int safePage = Math.max(page, 1);
        int safeSize = Math.min(Math.max(size, 1), MAX_PAGE_SIZE);
        Page<JudgeCase> result = judgeCaseMapper.selectPage(new Page<>(safePage, safeSize),
                new QueryWrapper<JudgeCase>()
                        .eq("confidence", JudgeCaseService.CONFIDENCE_PENDING)
                        .orderByAsc("id"));
        List<JudgeCase> cases = result.getRecords();
        if (cases.isEmpty()) {
            return new PageResult<>(List.of(), result.getTotal(), result.getCurrent(), result.getSize());
        }
        List<Long> questionIds = cases.stream().map(JudgeCase::getQuestionId).distinct().toList();
        Map<Long, Question> questions = questionMapper.selectBatchIds(questionIds).stream()
                .collect(Collectors.toMap(Question::getId, Function.identity()));
        List<AdminCaseVO> records = cases.stream().map(c -> {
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
        return new PageResult<>(records, result.getTotal(), result.getCurrent(), result.getSize());
    }
}
