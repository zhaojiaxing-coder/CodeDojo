package com.codedojo.controller.question;

import com.codedojo.common.Result;
import com.codedojo.model.dto.plan.ReAuditResult;
import com.codedojo.model.dto.question.TestcaseRequest;
import com.codedojo.model.dto.question.TestcaseVO;
import com.codedojo.security.LoginUser;
import com.codedojo.service.question.TestcaseService;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
public class TestcaseController {

    private final TestcaseService testcaseService;

    public TestcaseController(TestcaseService testcaseService) {
        this.testcaseService = testcaseService;
    }

    @GetMapping("/api/questions/{slug}/testcases")
    public Result<List<TestcaseVO>> list(@PathVariable String slug,
                                         @AuthenticationPrincipal LoginUser user) {
        return Result.ok(testcaseService.list(slug));
    }

    @PostMapping("/api/questions/{slug}/testcases")
    public Result<TestcaseVO> add(@PathVariable String slug,
                                  @Valid @RequestBody TestcaseRequest req,
                                  @AuthenticationPrincipal LoginUser user) {
        return Result.ok(testcaseService.add(slug, req));
    }

    @PostMapping("/api/questions/{slug}/re-audit")
    public Result<ReAuditResult> reAudit(@PathVariable String slug,
                                         @AuthenticationPrincipal LoginUser user) {
        return Result.ok(testcaseService.reAudit(slug));
    }
}
