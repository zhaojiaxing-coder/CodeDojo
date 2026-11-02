package com.codedojo.question.browse.application;

import com.codedojo.question.browse.model.dto.QuestionDetailVO;
import com.codedojo.question.model.entity.Question;
import com.codedojo.question.model.entity.UserQuestionProgress;
import com.codedojo.question.model.enums.QuestionStatus;
import com.codedojo.question.persistence.QuestionMapper;
import com.codedojo.question.persistence.UserQuestionProgressMapper;
import com.codedojo.question.model.entity.Favorite;
import com.codedojo.question.persistence.FavoriteMapper;
import com.codedojo.question.support.QuestionCacheInvalidator;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@Transactional
class QuestionBrowseServiceIntegrationTest {

    @Autowired
    private QuestionBrowseService questionBrowseService;
    @Autowired
    private QuestionCacheInvalidator questionCacheInvalidator;
    @Autowired
    private QuestionMapper questionMapper;
    @Autowired
    private UserQuestionProgressMapper userQuestionProgressMapper;
    @Autowired
    private FavoriteMapper favoriteMapper;

    @AfterEach
    void clearCatalogCache() {
        questionCacheInvalidator.evictCatalog();
    }

    @Test
    void contentCacheDoesNotHideUserProgressOrFavoriteState() {
        Long userId = 91L;
        Question question = new Question();
        question.setSlug("cache-state-" + System.nanoTime());
        question.setTitle("Cache State");
        question.setConvertStatus("ok");
        questionMapper.insert(question);

        QuestionDetailVO first = questionBrowseService.detail(question.getSlug(), userId);
        assertThat(first.getStatus()).isEqualTo(QuestionStatus.TODO.value);
        assertThat(first.isFavorite()).isFalse();

        UserQuestionProgress progress = new UserQuestionProgress();
        progress.setUserId(userId);
        progress.setQuestionId(question.getId());
        progress.setStatus(QuestionStatus.SOLVED.value);
        userQuestionProgressMapper.insert(progress);
        Favorite favorite = new Favorite();
        favorite.setUserId(userId);
        favorite.setQuestionId(question.getId());
        favoriteMapper.insert(favorite);

        QuestionDetailVO second = questionBrowseService.detail(question.getSlug(), userId);

        assertThat(second.getStatus()).isEqualTo(QuestionStatus.SOLVED.value);
        assertThat(second.isFavorite()).isTrue();
    }
}
