package com.codedojo.controller;

import com.codedojo.common.Result;
import com.codedojo.model.dto.DraftRequest;
import com.codedojo.model.dto.PageResult;
import com.codedojo.model.dto.QuestionDetail;
import com.codedojo.model.dto.QuestionListItem;
import com.codedojo.model.dto.QuestionQuery;
import com.codedojo.security.LoginUser;
import com.codedojo.service.QuestionDraftService;
import com.codedojo.service.QuestionService;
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
public class QuestionController {

    private final QuestionService questionService;
    private final QuestionDraftService questionDraftService;

    public QuestionController(QuestionService questionService, QuestionDraftService questionDraftService) {
        this.questionService = questionService;
        this.questionDraftService = questionDraftService;
    }

    @GetMapping
    public Result<PageResult<QuestionListItem>> list(QuestionQuery query,
                                                     @AuthenticationPrincipal LoginUser user) {
        return Result.ok(questionService.page(query, user == null ? null : user.getId()));
    }

    @GetMapping("/random")
    public Result<QuestionDetail> random(@RequestParam(required = false) Integer difficulty,
                                         @RequestParam(required = false) String tag,
                                         @RequestParam(required = false) String status,
                                         @AuthenticationPrincipal LoginUser user) {
        return Result.ok(questionService.random(difficulty, tag, status,
                user == null ? null : user.getId()));
    }

    @GetMapping("/{slug}")
    public Result<QuestionDetail> detail(@PathVariable String slug,
                                         @AuthenticationPrincipal LoginUser user) {
        return Result.ok(questionService.detail(slug, user == null ? null : user.getId()));
    }

    @GetMapping("/{slug}/draft")
    public Result<String> getDraft(@PathVariable String slug,
                                   @AuthenticationPrincipal LoginUser user) {
        return Result.ok(questionDraftService.getDraft(slug, user == null ? null : user.getId()));
    }

    @PutMapping("/{slug}/draft")
    public Result<Void> saveDraft(@PathVariable String slug,
                                  @RequestBody DraftRequest req,
                                  @AuthenticationPrincipal LoginUser user) {
        questionDraftService.saveDraft(slug, user == null ? null : user.getId(), req.getCode());
        return Result.ok(null);
    }
}
