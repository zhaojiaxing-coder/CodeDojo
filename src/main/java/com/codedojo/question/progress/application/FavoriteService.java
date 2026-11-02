package com.codedojo.question.progress.application;

import com.codedojo.question.progress.model.dto.FavoriteVO;

import java.util.List;

public interface FavoriteService {

    /** 切换收藏状态，幂等；返回切换后是否处于收藏态。 */
    boolean toggle(Long questionId, Long userId);

    List<FavoriteVO> list(Long userId);
}
