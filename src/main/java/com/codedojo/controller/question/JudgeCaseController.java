package com.codedojo.controller.question;

import com.codedojo.common.Result;
import com.codedojo.model.dto.plan.ReAuditResult;
import com.codedojo.model.dto.question.JudgeCaseRequest;
import com.codedojo.model.dto.question.JudgeCaseVO;
import com.codedojo.security.LoginUser;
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

    @GetMapping("/api/questions/{slug}/judge-cases")
    public Result<List<JudgeCaseVO>> list(@PathVariable String slug,
                                         @AuthenticationPrincipal LoginUser user) {
        return Result.ok(judgeCaseService.list(slug));
    }

    @PostMapping("/api/questions/{slug}/judge-cases")
    public Result<JudgeCaseVO> add(@PathVariable String slug,
                                  @Valid @RequestBody JudgeCaseRequest req,
                                  @AuthenticationPrincipal LoginUser user) {
        return Result.ok(judgeCaseService.add(slug, req));
    }

    @PostMapping("/api/questions/{slug}/re-audit")
    public Result<ReAuditResult> reAudit(@PathVariable String slug,
                                         @AuthenticationPrincipal LoginUser user) {
        return Result.ok(judgeCaseService.reAudit(slug));
    }
}
