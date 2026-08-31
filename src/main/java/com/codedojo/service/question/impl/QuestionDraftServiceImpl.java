package com.codedojo.service.question.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.codedojo.mapper.QuestionDraftMapper;
import com.codedojo.model.entity.question.QuestionDraft;
import com.codedojo.service.question.QuestionDraftService;
import com.codedojo.service.question.QuestionService;
import org.springframework.stereotype.Service;

@Service
public class QuestionDraftServiceImpl implements QuestionDraftService {

    private final QuestionDraftMapper questionDraftMapper;
    private final QuestionService questionService;

    public QuestionDraftServiceImpl(QuestionDraftMapper questionDraftMapper, QuestionService questionService) {
        this.questionDraftMapper = questionDraftMapper;
        this.questionService = questionService;
    }

    @Override
    public String getDraft(String slug, Long userId, String language) {
        Long qid = questionService.requireQuestion(slug).getId();
        QuestionDraft d = questionDraftMapper.selectOne(new QueryWrapper<QuestionDraft>()
                .eq("user_id", userId).eq("question_id", qid)
                .eq("language", normalizeLanguage(language)));
        return d == null ? null : d.getCode();
    }

    @Override
    public void saveDraft(String slug, Long userId, String code, String language) {
        Long qid = questionService.requireQuestion(slug).getId();
        QuestionDraft d = questionDraftMapper.selectOne(new QueryWrapper<QuestionDraft>()
                .eq("user_id", userId).eq("question_id", qid)
                .eq("language", normalizeLanguage(language)));
        if (d == null) {
            d = new QuestionDraft();
            d.setUserId(userId);
            d.setQuestionId(qid);
            d.setLanguage(normalizeLanguage(language));
            d.setCode(code);
            questionDraftMapper.insert(d);
        } else {
            d.setCode(code);
            questionDraftMapper.updateById(d);
        }
    }

    private String normalizeLanguage(String language) {
        return language == null || language.isBlank() ? "java" : language.trim().toLowerCase();
    }
}
