package com.codedojo.question.submission.api;

import com.codedojo.common.RateLimit;
import com.codedojo.common.Result;
import com.codedojo.common.model.PageResult;
import com.codedojo.question.submission.model.dto.RunRequest;
import com.codedojo.question.submission.model.dto.RunResultVO;
import com.codedojo.question.submission.model.dto.SubmissionQueryRequest;
import com.codedojo.question.submission.model.dto.SubmitCodeRequest;
import com.codedojo.question.submission.model.dto.SubmissionVO;
import com.codedojo.security.AuthenticatedPrincipal;
import com.codedojo.question.submission.application.RunCodeService;
import com.codedojo.question.submission.application.SubmitCodeService;
import com.codedojo.question.submission.application.SubmissionQueryService;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
public class SubmissionController {

    private final RunCodeService runCodeService;
    private final SubmitCodeService submitCodeService;
    private final SubmissionQueryService submissionQueryService;

    public SubmissionController(RunCodeService runCodeService, SubmitCodeService submitCodeService,
                                SubmissionQueryService submissionQueryService) {
        this.runCodeService = runCodeService;
        this.submitCodeService = submitCodeService;
        this.submissionQueryService = submissionQueryService;
    }

    @RateLimit(limit = 30, windowSeconds = 60)
    @PostMapping("/api/questions/{slug}/run")
    public Result<RunResultVO> run(@PathVariable String slug,
                                 @Valid @RequestBody RunRequest request,
                                 @AuthenticationPrincipal AuthenticatedPrincipal user) {
        return Result.ok(runCodeService.run(slug, request.getCode(), request.getInput(),
                request.getLanguage(), request.getMode()));
    }

    @RateLimit(limit = 30, windowSeconds = 60)
    @PostMapping("/api/questions/{slug}/submit")
    public Result<Long> submit(@PathVariable String slug,
                               @Valid @RequestBody SubmitCodeRequest request,
                               @AuthenticationPrincipal AuthenticatedPrincipal user) {
        return Result.ok(submitCodeService.submit(
                slug, request.getCode(), user.getId(), request.getLanguage()));
    }

    /**
     * 全局提交记录：GET /api/submissions?verdict=AC&page=1&size=20
     *
     * <p>筛选与分页参数都走 URL——刷新、后退、分享链接都能还原现场。</p>
     */
    @GetMapping("/api/submissions")
    public Result<PageResult<SubmissionVO>> list(@Valid SubmissionQueryRequest query,
                                                 @AuthenticationPrincipal AuthenticatedPrincipal user) {
        return Result.ok(submissionQueryService.listAllSubmissions(query, user.getId()));
    }

    @GetMapping("/api/submissions/{id}")
    public Result<SubmissionVO> get(@PathVariable Long id,
                                    @AuthenticationPrincipal AuthenticatedPrincipal user) {
        return Result.ok(submissionQueryService.getSubmission(id, user.getId()));
    }

    @GetMapping("/api/questions/{slug}/submissions")
    public Result<List<SubmissionVO>> history(@PathVariable String slug,
                                              @AuthenticationPrincipal AuthenticatedPrincipal user) {
        return Result.ok(submissionQueryService.listSubmissions(slug, user.getId()));
    }
}
