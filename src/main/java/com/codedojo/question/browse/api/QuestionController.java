package com.codedojo.question.browse.api;

import com.codedojo.common.Result;
import com.codedojo.question.browse.model.dto.DraftRequest;
import com.codedojo.common.model.PageResult;
import com.codedojo.question.browse.model.dto.QuestionDetail;
import com.codedojo.question.browse.model.dto.QuestionListItem;
import com.codedojo.question.browse.model.dto.QuestionNeighbors;
import com.codedojo.question.browse.model.dto.QuestionQuery;
import com.codedojo.security.LoginUser;
import com.codedojo.question.draft.application.QuestionDraftService;
import com.codedojo.question.browse.application.QuestionBrowseService;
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
public class QuestionController {

    private final QuestionBrowseService questionBrowseService;
    private final QuestionDraftService questionDraftService;

    public QuestionController(QuestionBrowseService questionBrowseService,
                              QuestionDraftService questionDraftService) {
        this.questionBrowseService = questionBrowseService;
        this.questionDraftService = questionDraftService;
    }

    @GetMapping
    public Result<PageResult<QuestionListItem>> list(QuestionQuery query,
                                                     @AuthenticationPrincipal LoginUser user) {
        return Result.ok(questionBrowseService.page(query, user == null ? null : user.getId()));
    }

    @GetMapping("/random")
    public Result<QuestionDetail> random(@RequestParam(required = false) Integer difficulty,
                                         @RequestParam(required = false) String tag,
                                         @RequestParam(required = false) String status,
                                         @AuthenticationPrincipal LoginUser user) {
        return Result.ok(questionBrowseService.random(difficulty, tag, status,
                user == null ? null : user.getId()));
    }

    @GetMapping("/{slug}")
    public Result<QuestionDetail> detail(@PathVariable String slug,
                                         @AuthenticationPrincipal LoginUser user) {
        return Result.ok(questionBrowseService.detail(slug, user == null ? null : user.getId()));
    }

    @GetMapping("/{slug}/neighbors")
    public Result<QuestionNeighbors> neighbors(@PathVariable String slug,
                                               @AuthenticationPrincipal LoginUser user) {
        return Result.ok(questionBrowseService.neighbors(slug, user == null ? null : user.getId()));
    }

    @GetMapping("/{slug}/draft")
    public Result<String> getDraft(@PathVariable String slug,
                                   @RequestParam(required = false) String language,
                                   @AuthenticationPrincipal LoginUser user) {
        return Result.ok(questionDraftService.getDraft(slug, user == null ? null : user.getId(), language));
    }

    @PutMapping("/{slug}/draft")
    public Result<Void> saveDraft(@PathVariable String slug,
                                  @Valid @RequestBody DraftRequest request,
                                  @AuthenticationPrincipal LoginUser user) {
        questionDraftService.saveDraft(slug, user == null ? null : user.getId(), request.getCode(), request.getLanguage());
        return Result.ok(null);
    }
}
