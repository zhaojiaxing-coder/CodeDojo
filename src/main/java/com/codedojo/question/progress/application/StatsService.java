package com.codedojo.question.progress.application;

import com.codedojo.question.progress.model.dto.StatsVO;

public interface StatsService {

    StatsVO stats(Long userId);
}
