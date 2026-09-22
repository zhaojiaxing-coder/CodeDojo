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
        Long questionId = questionService.requireQuestion(slug).getId();
        QuestionDraft draft = questionDraftMapper.selectOne(new QueryWrapper<QuestionDraft>()
                .eq("user_id", userId).eq("question_id", questionId)
                .eq("language", normalizeLanguage(language)));
        return draft == null ? null : draft.getCode();
    }

    @Override
    public void saveDraft(String slug, Long userId, String code, String language) {
        Long questionId = questionService.requireQuestion(slug).getId();
        QuestionDraft draft = questionDraftMapper.selectOne(new QueryWrapper<QuestionDraft>()
                .eq("user_id", userId).eq("question_id", questionId)
                .eq("language", normalizeLanguage(language)));
        if (draft == null) {
            draft = new QuestionDraft();
            draft.setUserId(userId);
            draft.setQuestionId(questionId);
            draft.setLanguage(normalizeLanguage(language));
            draft.setCode(code);
            questionDraftMapper.insert(draft);
        } else {
            draft.setCode(code);
            questionDraftMapper.updateById(draft);
        }
    }

    private String normalizeLanguage(String language) {
        return language == null || language.isBlank() ? "java" : language.trim().toLowerCase();
    }
}
