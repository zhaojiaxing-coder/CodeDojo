package com.codedojo.question.draft.api;

import com.codedojo.common.RateLimit;
import com.codedojo.common.Result;
import com.codedojo.question.draft.model.dto.SaveDraftRequest;
import com.codedojo.question.draft.application.QuestionDraftService;
import com.codedojo.security.AuthenticatedPrincipal;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/questions")
public class QuestionDraftController {

    private final QuestionDraftService questionDraftService;

    public QuestionDraftController(QuestionDraftService questionDraftService) {
        this.questionDraftService = questionDraftService;
    }

    @GetMapping("/{slug}/draft")
    public Result<String> getDraft(@PathVariable String slug,
                                   @RequestParam(required = false) String language,
                                   @AuthenticationPrincipal AuthenticatedPrincipal user) {
        return Result.ok(questionDraftService.getDraft(slug, user.getId(), language));
    }

    @PutMapping("/{slug}/draft")
    @RateLimit(limit = 120, windowSeconds = 60)
    public Result<Void> saveDraft(@PathVariable String slug,
                                  @Valid @RequestBody SaveDraftRequest request,
                                  @AuthenticationPrincipal AuthenticatedPrincipal user) {
        questionDraftService.saveDraft(
                slug, user.getId(), request.getCode(), request.getLanguage());
        return Result.ok(null);
    }
}
