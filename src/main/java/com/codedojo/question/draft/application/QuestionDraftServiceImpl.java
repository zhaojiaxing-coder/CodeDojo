package com.codedojo.question.draft.application;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.codedojo.question.persistence.QuestionDraftMapper;
import com.codedojo.question.model.entity.QuestionDraft;
import com.codedojo.question.draft.application.QuestionDraftService;
import com.codedojo.question.browse.application.QuestionLookupService;
import org.springframework.stereotype.Service;

@Service
public class QuestionDraftServiceImpl implements QuestionDraftService {

    private final QuestionDraftMapper questionDraftMapper;
    private final QuestionLookupService questionLookupService;

    public QuestionDraftServiceImpl(QuestionDraftMapper questionDraftMapper,
                                    QuestionLookupService questionLookupService) {
        this.questionDraftMapper = questionDraftMapper;
        this.questionLookupService = questionLookupService;
    }

    @Override
    public String getDraft(String slug, Long userId, String language) {
        Long questionId = questionLookupService.requireQuestion(slug).getId();
        QuestionDraft draft = questionDraftMapper.selectOne(new QueryWrapper<QuestionDraft>()
                .eq("user_id", userId).eq("question_id", questionId)
                .eq("language", normalizeLanguage(language)));
        return draft == null ? null : draft.getCode();
    }

    @Override
    public void saveDraft(String slug, Long userId, String code, String language) {
        Long questionId = questionLookupService.requireQuestion(slug).getId();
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
