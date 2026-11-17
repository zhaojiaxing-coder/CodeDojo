package com.codedojo.question.daily.api;

import com.codedojo.common.RateLimit;
import com.codedojo.common.Result;
import com.codedojo.question.daily.application.DailyChallengeService;
import com.codedojo.question.daily.model.dto.DailyChallengeVO;
import com.codedojo.security.AuthenticatedPrincipal;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/daily")
public class DailyChallengeController {

    private final DailyChallengeService dailyChallengeService;

    public DailyChallengeController(DailyChallengeService dailyChallengeService) {
        this.dailyChallengeService = dailyChallengeService;
    }

    /** 今天的每日一题，附带最近 days 天的完成记录（含今天）。 */
    @GetMapping
    @RateLimit(limit = 60, windowSeconds = 60)
    public Result<DailyChallengeVO> today(@RequestParam(required = false) Integer days,
                                          @AuthenticationPrincipal AuthenticatedPrincipal user) {
        return Result.ok(dailyChallengeService.today(user.getId(), days));
    }
}
