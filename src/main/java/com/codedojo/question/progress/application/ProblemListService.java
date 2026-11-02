package com.codedojo.question.progress.application;

import com.codedojo.question.progress.model.dto.ProblemListItemVO;
import com.codedojo.question.progress.model.dto.ProblemListRequest;
import com.codedojo.question.progress.model.dto.ProblemListVO;

import java.util.List;

public interface ProblemListService {

    ProblemListVO create(Long userId, ProblemListRequest request);

    List<ProblemListVO> myLists(Long userId);

    List<ProblemListItemVO> items(Long listId, Long userId);

    void addItem(Long listId, Long userId, Long questionId);

    void removeItem(Long listId, Long userId, Long questionId);

    void deleteList(Long listId, Long userId);
}
