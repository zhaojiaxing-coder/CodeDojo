package com.codedojo.question.progress.api;

import com.codedojo.common.Result;
import com.codedojo.question.progress.model.dto.StatsVO;
import com.codedojo.security.AuthenticatedPrincipal;
import com.codedojo.question.progress.application.StatsService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/stats")
public class StatsController {

    private final StatsService statsService;

    public StatsController(StatsService statsService) {
        this.statsService = statsService;
    }

    @GetMapping
    public Result<StatsVO> stats(@AuthenticationPrincipal AuthenticatedPrincipal user) {
        return Result.ok(statsService.stats(user.getId()));
    }
}
