package com.codedojo.question.progress.application;

import com.codedojo.question.persistence.ProblemListMapper;
import com.codedojo.question.persistence.ProblemListItemMapper;
import com.codedojo.question.persistence.QuestionMapper;
import com.codedojo.question.persistence.UserQuestionProgressMapper;
import com.codedojo.question.progress.model.entity.ProblemList;
import com.codedojo.question.progress.model.entity.ProblemListItem;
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

class ProblemListServiceImplTest {

    @Test
    void addingSameQuestionTwiceRemainsIdempotentUnderUniqueKeyRace() {
        ProblemListMapper problemListMapper = mock(ProblemListMapper.class);
        ProblemListItemMapper itemMapper = mock(ProblemListItemMapper.class);
        QuestionMapper questionMapper = mock(QuestionMapper.class);
        UserQuestionProgressMapper statusMapper = mock(UserQuestionProgressMapper.class);
        ProblemListServiceImpl service = new ProblemListServiceImpl(
                problemListMapper, itemMapper, questionMapper, statusMapper, Clock.systemUTC());

        ProblemList list = new ProblemList();
        list.setId(5L);
        list.setUserId(7L);
        when(problemListMapper.selectById(5L)).thenReturn(list);
        Question question = new Question();
        question.setId(9L);
        when(questionMapper.selectById(9L)).thenReturn(question);
        when(itemMapper.selectCount(any())).thenReturn(0L);
        when(itemMapper.insert(any(com.codedojo.question.progress.model.entity.ProblemListItem.class)))
                .thenThrow(new DuplicateKeyException("uk_list_question"));

        assertThatCode(() -> service.addItem(5L, 7L, 9L)).doesNotThrowAnyException();
    }

    @Test
    void myListsLoadsItemsAndSolvedStatesInTwoQueries() {
        ProblemListMapper problemListMapper = mock(ProblemListMapper.class);
        ProblemListItemMapper itemMapper = mock(ProblemListItemMapper.class);
        QuestionMapper questionMapper = mock(QuestionMapper.class);
        UserQuestionProgressMapper statusMapper = mock(UserQuestionProgressMapper.class);
        ProblemListServiceImpl service = new ProblemListServiceImpl(
                problemListMapper, itemMapper, questionMapper, statusMapper, Clock.systemUTC());

        ProblemList first = list(5L, "first");
        ProblemList second = list(6L, "second");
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

    private ProblemList list(Long id, String name) {
        ProblemList list = new ProblemList();
        list.setId(id);
        list.setName(name);
        return list;
    }

    private ProblemListItem item(Long listId, Long questionId) {
        ProblemListItem item = new ProblemListItem();
        item.setListId(listId);
        item.setQuestionId(questionId);
        return item;
    }
}
