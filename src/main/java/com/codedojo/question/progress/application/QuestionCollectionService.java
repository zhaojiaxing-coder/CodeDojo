package com.codedojo.question.progress.application;

import com.codedojo.question.progress.model.dto.QuestionCollectionItemVO;
import com.codedojo.question.progress.model.dto.QuestionCollectionRequest;
import com.codedojo.question.progress.model.dto.QuestionCollectionVO;

import java.util.List;

public interface QuestionCollectionService {

    QuestionCollectionVO create(Long userId, QuestionCollectionRequest request);

    List<QuestionCollectionVO> myLists(Long userId);

    List<QuestionCollectionItemVO> items(Long listId, Long userId);

    void addItem(Long listId, Long userId, Long questionId);

    void removeItem(Long listId, Long userId, Long questionId);

    void deleteList(Long listId, Long userId);
}
