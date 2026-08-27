package com.codedojo.service.question;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.codedojo.mapper.QuestionDraftMapper;
import com.codedojo.model.entity.question.QuestionDraft;
import org.springframework.stereotype.Service;

@Service
public class QuestionDraftService {

    private final QuestionDraftMapper questionDraftMapper;
    private final QuestionService questionService;

    public QuestionDraftService(QuestionDraftMapper questionDraftMapper, QuestionService questionService) {
        this.questionDraftMapper = questionDraftMapper;
        this.questionService = questionService;
    }

    public String getDraft(String slug, Long userId) {
        Long qid = questionService.requireQuestion(slug).getId();
        QuestionDraft d = questionDraftMapper.selectOne(new QueryWrapper<QuestionDraft>()
                .eq("user_id", userId).eq("question_id", qid));
        return d == null ? null : d.getCode();
    }

    public void saveDraft(String slug, Long userId, String code) {
        Long qid = questionService.requireQuestion(slug).getId();
        QuestionDraft d = questionDraftMapper.selectOne(new QueryWrapper<QuestionDraft>()
                .eq("user_id", userId).eq("question_id", qid));
        if (d == null) {
            d = new QuestionDraft();
            d.setUserId(userId);
            d.setQuestionId(qid);
            d.setCode(code);
            questionDraftMapper.insert(d);
        } else {
            d.setCode(code);
            questionDraftMapper.updateById(d);
        }
    }
}
