package com.codedojo.service.plan;

import com.codedojo.model.dto.plan.ProblemListItemVO;
import com.codedojo.model.dto.plan.ProblemListRequest;
import com.codedojo.model.dto.plan.ProblemListVO;

import java.util.List;

public interface ProblemListService {

    ProblemListVO create(Long userId, ProblemListRequest request);

    List<ProblemListVO> myLists(Long userId);

    List<ProblemListItemVO> items(Long listId, Long userId);

    void addItem(Long listId, Long userId, Long questionId);

    void removeItem(Long listId, Long userId, Long questionId);

    void deleteList(Long listId, Long userId);
}
