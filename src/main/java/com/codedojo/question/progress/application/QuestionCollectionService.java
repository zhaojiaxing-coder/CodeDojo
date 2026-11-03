package com.codedojo.question.progress.application;

import com.codedojo.question.progress.model.dto.QuestionCollectionItemVO;
import com.codedojo.question.progress.model.dto.QuestionCollectionRequest;
import com.codedojo.question.progress.model.dto.QuestionCollectionVO;

import java.util.List;

public interface QuestionCollectionService {

    QuestionCollectionVO create(Long userId, QuestionCollectionRequest request);

    List<QuestionCollectionVO> listMine(Long userId);

    List<QuestionCollectionItemVO> listItems(Long collectionId, Long userId);

    void addItem(Long collectionId, Long userId, Long questionId);

    void removeItem(Long collectionId, Long userId, Long questionId);

    void deleteCollection(Long collectionId, Long userId);
}
