package com.codedojo.question.progress.application;

import com.codedojo.question.persistence.ProblemListMapper;
import com.codedojo.question.persistence.ProblemListItemMapper;
import com.codedojo.question.persistence.QuestionMapper;
import com.codedojo.question.persistence.QuestionStatusMapper;
import com.codedojo.question.progress.model.entity.ProblemList;
import com.codedojo.question.model.entity.Question;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DuplicateKeyException;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ProblemListServiceImplTest {

    @Test
    void addingSameQuestionTwiceRemainsIdempotentUnderUniqueKeyRace() {
        ProblemListMapper problemListMapper = mock(ProblemListMapper.class);
        ProblemListItemMapper itemMapper = mock(ProblemListItemMapper.class);
        QuestionMapper questionMapper = mock(QuestionMapper.class);
        QuestionStatusMapper statusMapper = mock(QuestionStatusMapper.class);
        ProblemListServiceImpl service = new ProblemListServiceImpl(
                problemListMapper, itemMapper, questionMapper, statusMapper);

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
}
