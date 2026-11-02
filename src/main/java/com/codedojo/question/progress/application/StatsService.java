package com.codedojo.question.progress.application;

import com.codedojo.question.progress.model.dto.StatsDTO;

public interface StatsService {

    StatsDTO stats(Long userId);
}
