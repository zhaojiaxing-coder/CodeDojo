package com.codedojo.question.progress.api;

import com.codedojo.common.Result;
import com.codedojo.question.progress.model.dto.StatsDTO;
import com.codedojo.security.LoginUser;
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
    public Result<StatsDTO> stats(@AuthenticationPrincipal LoginUser user) {
        return Result.ok(statsService.stats(user == null ? null : user.getId()));
    }
}
