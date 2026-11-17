package com.codedojo.question.submission.api;

import com.codedojo.common.RateLimit;
import com.codedojo.common.Result;
import com.codedojo.question.submission.application.RejudgeService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

/** 管理端提交运维。 */
@RestController
public class AdminSubmissionController {

    private final RejudgeService rejudgeService;

    public AdminSubmissionController(RejudgeService rejudgeService) {
        this.rejudgeService = rejudgeService;
    }

    /** 重新判题：只允许已完成（done）的提交。 */
    @PreAuthorize("hasRole('ADMIN')")
    @RateLimit(limit = 10, windowSeconds = 60)
    @PostMapping("/api/admin/submissions/{id}/rejudge")
    public Result<Void> rejudge(@PathVariable Long id) {
        rejudgeService.rejudge(id);
        return Result.ok(null);
    }
}
