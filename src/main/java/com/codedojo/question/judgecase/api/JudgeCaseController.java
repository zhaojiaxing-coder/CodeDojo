package com.codedojo.question.judgecase.api;

import com.codedojo.common.RateLimit;
import com.codedojo.common.Result;
import com.codedojo.common.model.PageResult;
import com.codedojo.question.judgecase.application.AdminCaseService;
import com.codedojo.question.judgecase.application.JudgeCaseService;
import com.codedojo.question.judgecase.model.dto.AdminCaseVO;
import com.codedojo.question.judgecase.model.dto.JudgeCaseRequest;
import com.codedojo.question.judgecase.model.dto.JudgeCaseVO;
import com.codedojo.question.judgecase.model.dto.ReAuditVO;
import com.codedojo.security.AuthenticatedPrincipal;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
public class JudgeCaseController {

    private final JudgeCaseService judgeCaseService;
    private final AdminCaseService adminCaseService;

    public JudgeCaseController(JudgeCaseService judgeCaseService, AdminCaseService adminCaseService) {
        this.judgeCaseService = judgeCaseService;
        this.adminCaseService = adminCaseService;
    }

    /** 管理端待审核队列：GET /api/admin/judge-cases?page=&size= */
    @PreAuthorize("hasRole('ADMIN')")
    @GetMapping("/api/admin/judge-cases")
    public Result<PageResult<AdminCaseVO>> pendingCases(
            @RequestParam(name = "page", defaultValue = "1") int page,
            @RequestParam(name = "size", defaultValue = "20") int size) {
        return Result.ok(adminCaseService.listPending(page, size));
    }

    /** 普通用户只拿得到题目自带的官方示例；非官方用例与审核字段仅管理员可见。 */
    @GetMapping("/api/questions/{slug}/judge-cases")
    public Result<List<JudgeCaseVO>> list(@PathVariable String slug,
                                          @AuthenticationPrincipal AuthenticatedPrincipal user) {
        return Result.ok(judgeCaseService.list(slug, user.isAdmin()));
    }

    /** 任意登录用户可提交候选用例：默认 pending、不参与正式判题，管理员审核通过后才启用。 */
    @RateLimit(limit = 20, windowSeconds = 60)
    @PostMapping("/api/questions/{slug}/judge-cases")
    public Result<JudgeCaseVO> add(@PathVariable String slug,
                                   @Valid @RequestBody JudgeCaseRequest request) {
        return Result.ok(judgeCaseService.add(slug, request));
    }

    /** 管理员审核：通过用例，参与正式判题。 */
    @PreAuthorize("hasRole('ADMIN')")
    @PostMapping("/api/judge-cases/{id}/approve")
    public Result<JudgeCaseVO> approve(@PathVariable Long id) {
        return Result.ok(judgeCaseService.approve(id));
    }

    /** 管理员审核：驳回用例。 */
    @PreAuthorize("hasRole('ADMIN')")
    @PostMapping("/api/judge-cases/{id}/reject")
    public Result<JudgeCaseVO> reject(@PathVariable Long id) {
        return Result.ok(judgeCaseService.reject(id));
    }

    /** 重型操作（重放参考解 + AI 共识审计）：仅管理员，且限流。 */
    @PreAuthorize("hasRole('ADMIN')")
    @RateLimit(limit = 5, windowSeconds = 60)
    @PostMapping("/api/questions/{slug}/re-audit")
    public Result<ReAuditVO> reAudit(@PathVariable String slug,
                                         @RequestParam(name = "dryRun", defaultValue = "true") boolean dryRun) {
        return Result.ok(judgeCaseService.reAudit(slug, dryRun));
    }
}
