package com.codedojo.question.draft.application;

public interface QuestionDraftService {

    String getDraft(String slug, Long userId, String language);

    void saveDraft(String slug, Long userId, String code, String language);
}
