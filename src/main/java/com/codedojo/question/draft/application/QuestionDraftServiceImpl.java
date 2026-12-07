package com.codedojo.question.draft.application;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.codedojo.judge.language.LanguageRegistry;
import com.codedojo.question.mapper.QuestionDraftMapper;
import com.codedojo.question.model.entity.QuestionDraft;
import com.codedojo.question.draft.application.QuestionDraftService;
import com.codedojo.question.support.QuestionLookupService;
import com.codedojo.security.SecurityUtil;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import java.util.Locale;

@Service
public class QuestionDraftServiceImpl implements QuestionDraftService {

    private final QuestionDraftMapper questionDraftMapper;
    private final QuestionLookupService questionLookupService;
    private final LanguageRegistry languageRegistry;

    public QuestionDraftServiceImpl(QuestionDraftMapper questionDraftMapper,
                                    QuestionLookupService questionLookupService,
                                    LanguageRegistry languageRegistry) {
        this.questionDraftMapper = questionDraftMapper;
        this.questionLookupService = questionLookupService;
        this.languageRegistry = languageRegistry;
    }

    @Override
    public String getDraft(String slug, Long userId, String language) {
        QuestionDraft draft = locateDraft(slug, userId, language).draft();
        return draft == null ? null : draft.getCode();
    }

    @Override
    public void saveDraft(String slug, Long userId, String code, String language) {
        DraftScope scope = locateDraft(slug, userId, language);
        QuestionDraft draft = scope.draft();
        if (draft == null) {
            draft = new QuestionDraft();
            draft.setUserId(userId);
            draft.setQuestionId(scope.questionId());
            draft.setLanguage(scope.languageKey());
            draft.setCode(code);
            try {
                questionDraftMapper.insert(draft);
            } catch (DuplicateKeyException ignored) {
                updateCode(userId, scope.questionId(), draft.getLanguage(), code);
            }
        } else {
            draft.setCode(code);
            questionDraftMapper.updateById(draft);
        }
    }

    /** 草稿定位口径：登录校验、语言归一、题目解析、按 (user, question, language) 查行。 */
    private DraftScope locateDraft(String slug, Long userId, String language) {
        SecurityUtil.requireLogin(userId);
        String languageKey = normalizedLanguage(language);
        Long questionId = questionLookupService.requireQuestion(slug).getId();
        QuestionDraft draft = questionDraftMapper.selectOne(new QueryWrapper<QuestionDraft>()
                .eq("user_id", userId).eq("question_id", questionId)
                .eq("language", languageKey));
        return new DraftScope(draft, questionId, languageKey);
    }

    private record DraftScope(QuestionDraft draft, Long questionId, String languageKey) {
    }

    private void updateCode(Long userId, Long questionId, String language, String code) {
        questionDraftMapper.update(null, new UpdateWrapper<QuestionDraft>()
                .eq("user_id", userId)
                .eq("question_id", questionId)
                .eq("language", language)
                .set("code", code));
    }

    private String normalizedLanguage(String language) {
        return languageRegistry.resolve(language).name().toLowerCase(Locale.ROOT);
    }
}
