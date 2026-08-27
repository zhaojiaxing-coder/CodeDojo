package com.codedojo.service.question;

public interface QuestionDraftService {

    String getDraft(String slug, Long userId);

    void saveDraft(String slug, Long userId, String code);
}
