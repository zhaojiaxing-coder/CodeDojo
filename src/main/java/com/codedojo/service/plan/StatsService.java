package com.codedojo.service.plan;

import com.codedojo.model.dto.plan.StatsDTO;

public interface StatsService {

    StatsDTO stats(Long userId);
}
