package com.codedojo.question.progress.application;

import com.codedojo.question.mapper.QuestionCollectionMapper;
import com.codedojo.question.mapper.QuestionCollectionItemMapper;
import com.codedojo.question.mapper.QuestionMapper;
import com.codedojo.question.mapper.UserQuestionProgressMapper;
import com.codedojo.question.progress.model.entity.QuestionCollection;
import com.codedojo.question.progress.model.entity.QuestionCollectionItem;
import com.codedojo.question.model.entity.Question;
import com.codedojo.question.model.entity.UserQuestionProgress;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DuplicateKeyException;

import java.util.List;
import java.time.Clock;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class QuestionCollectionServiceImplTest {

    @Test
    void addingSameQuestionTwiceRemainsIdempotentUnderUniqueKeyRace() {
        QuestionCollectionMapper problemListMapper = mock(QuestionCollectionMapper.class);
        QuestionCollectionItemMapper itemMapper = mock(QuestionCollectionItemMapper.class);
        QuestionMapper questionMapper = mock(QuestionMapper.class);
        UserQuestionProgressMapper statusMapper = mock(UserQuestionProgressMapper.class);
        QuestionCollectionServiceImpl service = new QuestionCollectionServiceImpl(
                problemListMapper, itemMapper, questionMapper, statusMapper, Clock.systemUTC());

        QuestionCollection list = new QuestionCollection();
        list.setId(5L);
        list.setUserId(7L);
        when(problemListMapper.selectById(5L)).thenReturn(list);
        Question question = new Question();
        question.setId(9L);
        when(questionMapper.selectById(9L)).thenReturn(question);
        when(itemMapper.selectCount(any())).thenReturn(0L);
        when(itemMapper.insert(any(com.codedojo.question.progress.model.entity.QuestionCollectionItem.class)))
                .thenThrow(new DuplicateKeyException("uk_list_question"));

        assertThatCode(() -> service.addItem(5L, 7L, 9L)).doesNotThrowAnyException();
    }

    @Test
    void myListsLoadsItemsAndSolvedStatesInTwoQueries() {
        QuestionCollectionMapper problemListMapper = mock(QuestionCollectionMapper.class);
        QuestionCollectionItemMapper itemMapper = mock(QuestionCollectionItemMapper.class);
        QuestionMapper questionMapper = mock(QuestionMapper.class);
        UserQuestionProgressMapper statusMapper = mock(UserQuestionProgressMapper.class);
        QuestionCollectionServiceImpl service = new QuestionCollectionServiceImpl(
                problemListMapper, itemMapper, questionMapper, statusMapper, Clock.systemUTC());

        QuestionCollection first = list(5L, "first");
        QuestionCollection second = list(6L, "second");
        when(problemListMapper.selectList(any())).thenReturn(List.of(first, second));
        when(itemMapper.selectList(any())).thenReturn(List.of(
                item(5L, 1L), item(5L, 2L), item(6L, 1L)));
        UserQuestionProgress solved = new UserQuestionProgress();
        solved.setQuestionId(1L);
        solved.setStatus("solved");
        when(statusMapper.selectList(any())).thenReturn(List.of(solved));

        var result = service.myLists(7L);

        assertThat(result).hasSize(2);
        assertThat(result.get(0).getTotal()).isEqualTo(2);
        assertThat(result.get(0).getSolved()).isEqualTo(1);
        assertThat(result.get(1).getTotal()).isEqualTo(1);
        assertThat(result.get(1).getSolved()).isEqualTo(1);
        verify(itemMapper, times(1)).selectList(any());
        verify(statusMapper, times(1)).selectList(any());
    }

    private QuestionCollection list(Long id, String name) {
        QuestionCollection list = new QuestionCollection();
        list.setId(id);
        list.setName(name);
        return list;
    }

    private QuestionCollectionItem item(Long listId, Long questionId) {
        QuestionCollectionItem item = new QuestionCollectionItem();
        item.setListId(listId);
        item.setQuestionId(questionId);
        return item;
    }
}
