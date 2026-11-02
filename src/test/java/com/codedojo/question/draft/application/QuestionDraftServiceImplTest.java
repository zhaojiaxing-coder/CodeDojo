package com.codedojo.question.draft.application;

import com.codedojo.common.BizException;
import com.codedojo.common.ErrorCode;
import com.codedojo.judge.language.JavaLanguage;
import com.codedojo.judge.language.LanguageRegistry;
import com.codedojo.question.browse.application.QuestionLookupService;
import com.codedojo.question.model.entity.Question;
import com.codedojo.question.persistence.QuestionDraftMapper;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DuplicateKeyException;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class QuestionDraftServiceImplTest {

    @Test
    void rejectsUnknownLanguageBeforeWriting() {
        QuestionDraftMapper mapper = mock(QuestionDraftMapper.class);
        QuestionLookupService lookup = mock(QuestionLookupService.class);
        QuestionDraftServiceImpl service = new QuestionDraftServiceImpl(
                mapper, lookup, new LanguageRegistry(List.of(new JavaLanguage())));

        assertThatThrownBy(() -> service.saveDraft("two-sum", 1L, "code", "Ruby"))
                .isInstanceOf(BizException.class)
                .satisfies(error -> {
                    BizException businessError = (BizException) error;
                    org.assertj.core.api.Assertions.assertThat(businessError.code)
                            .isEqualTo(ErrorCode.INVALID_LANGUAGE.code);
                });
        verify(mapper, never()).insert(any(com.codedojo.question.model.entity.QuestionDraft.class));
    }

    @Test
    void concurrentFirstSaveFallsBackToUpdateAfterUniqueKeyRace() {
        QuestionDraftMapper mapper = mock(QuestionDraftMapper.class);
        QuestionLookupService lookup = mock(QuestionLookupService.class);
        QuestionDraftServiceImpl service = new QuestionDraftServiceImpl(
                mapper, lookup, new LanguageRegistry(List.of(new JavaLanguage())));
        Question question = new Question();
        question.setId(3L);
        when(lookup.requireQuestion("two-sum")).thenReturn(question);
        when(mapper.selectOne(any())).thenReturn(null);
        when(mapper.insert(any(com.codedojo.question.model.entity.QuestionDraft.class)))
                .thenThrow(new DuplicateKeyException("uk_draft_language"));

        assertThatCode(() -> service.saveDraft("two-sum", 1L, "code", "Java"))
                .doesNotThrowAnyException();
        verify(mapper).update(org.mockito.ArgumentMatchers.isNull(), any());
    }
}
