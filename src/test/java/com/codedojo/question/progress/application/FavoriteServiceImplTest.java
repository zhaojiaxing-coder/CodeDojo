package com.codedojo.question.progress.application;

import com.codedojo.question.model.entity.Favorite;
import com.codedojo.question.model.entity.Question;
import com.codedojo.question.persistence.FavoriteMapper;
import com.codedojo.question.persistence.QuestionMapper;
import com.codedojo.question.browse.application.QuestionListAssembler;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DuplicateKeyException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class FavoriteServiceImplTest {

    @Test
    void concurrentFirstFavoriteIsTreatedAsAlreadyFavorited() {
        FavoriteMapper favoriteMapper = mock(FavoriteMapper.class);
        QuestionMapper questionMapper = mock(QuestionMapper.class);
        FavoriteServiceImpl service = new FavoriteServiceImpl(
                favoriteMapper, questionMapper, mock(QuestionListAssembler.class));
        Question question = new Question();
        question.setId(9L);
        when(questionMapper.selectById(9L)).thenReturn(question);
        when(favoriteMapper.selectOne(any())).thenReturn(null);
        when(favoriteMapper.insert(any(Favorite.class)))
                .thenThrow(new DuplicateKeyException("favorite.PRIMARY"));

        assertThat(service.toggle(9L, 7L)).isTrue();
    }
}
