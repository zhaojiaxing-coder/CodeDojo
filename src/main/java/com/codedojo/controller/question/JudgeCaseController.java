package com.codedojo.controller.question;

import com.codedojo.common.RateLimit;
import com.codedojo.common.Result;
import com.codedojo.model.dto.plan.ReAuditResult;
import com.codedojo.model.dto.question.JudgeCaseRequest;
import com.codedojo.model.dto.question.JudgeCaseVO;
import com.codedojo.security.LoginUser;
import com.codedojo.security.SecurityUtil;
import com.codedojo.service.question.JudgeCaseService;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
public class JudgeCaseController {

    private final JudgeCaseService judgeCaseService;

    public JudgeCaseController(JudgeCaseService judgeCaseService) {
        this.judgeCaseService = judgeCaseService;
    }

    /**
     * 普通用户只拿得到题目自带的官方示例；隐藏用例（consensus/approved）与审核字段仅管理员可见。
     */
    @GetMapping("/api/questions/{slug}/judge-cases")
    public Result<List<JudgeCaseVO>> list(@PathVariable String slug,
                                          @AuthenticationPrincipal LoginUser user) {
        return Result.ok(judgeCaseService.list(slug, user != null && user.isAdmin()));
    }

    /**
     * 任意登录用户可提交候选用例：默认 pending、不参与正式判题，管理员审核通过后才启用。
     */
    @RateLimit(limit = 20, windowSeconds = 60)
    @PostMapping("/api/questions/{slug}/judge-cases")
    public Result<JudgeCaseVO> add(@PathVariable String slug,
                                   @Valid @RequestBody JudgeCaseRequest req,
                                   @AuthenticationPrincipal LoginUser user) {
        return Result.ok(judgeCaseService.add(slug, req));
    }

    /** 管理员审核：通过用例，参与正式判题。 */
    @PostMapping("/api/judge-cases/{id}/approve")
    public Result<JudgeCaseVO> approve(@PathVariable Long id) {
        SecurityUtil.requireAdmin();
        return Result.ok(judgeCaseService.approve(id));
    }

    /** 管理员审核：驳回用例。 */
    @PostMapping("/api/judge-cases/{id}/reject")
    public Result<JudgeCaseVO> reject(@PathVariable Long id) {
        SecurityUtil.requireAdmin();
        return Result.ok(judgeCaseService.reject(id));
    }

    /**
     * 重型操作（重放参考解 + AI 共识审计）：仅管理员，且限流。
     */
    @RateLimit(limit = 5, windowSeconds = 60)
    @PostMapping("/api/questions/{slug}/re-audit")
    public Result<ReAuditResult> reAudit(@PathVariable String slug) {
        SecurityUtil.requireAdmin();
        return Result.ok(judgeCaseService.reAudit(slug));
    }
}
