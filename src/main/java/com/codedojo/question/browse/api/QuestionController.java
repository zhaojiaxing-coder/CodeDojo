package com.codedojo.question.browse.api;

import com.codedojo.common.Result;
import com.codedojo.common.RateLimit;
import com.codedojo.common.model.PageResult;
import com.codedojo.question.browse.model.dto.QuestionDetail;
import com.codedojo.question.browse.model.dto.QuestionListItem;
import com.codedojo.question.browse.model.dto.QuestionNeighbors;
import com.codedojo.question.browse.model.dto.QuestionQuery;
import com.codedojo.security.LoginUser;
import com.codedojo.question.browse.application.QuestionBrowseService;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/questions")
public class QuestionController {

    private final QuestionBrowseService questionBrowseService;

    public QuestionController(QuestionBrowseService questionBrowseService) {
        this.questionBrowseService = questionBrowseService;
    }

    @GetMapping
    @RateLimit(limit = 120, windowSeconds = 60)
    public Result<PageResult<QuestionListItem>> list(@Valid QuestionQuery query,
                                                     @AuthenticationPrincipal LoginUser user) {
        return Result.ok(questionBrowseService.page(query, user.getId()));
    }

    @GetMapping("/random")
    public Result<QuestionDetail> random(@RequestParam(required = false) Integer difficulty,
                                         @RequestParam(required = false) String tag,
                                         @RequestParam(required = false) String status,
                                         @AuthenticationPrincipal LoginUser user) {
        return Result.ok(questionBrowseService.random(difficulty, tag, status, user.getId()));
    }

    @GetMapping("/{slug}")
    public Result<QuestionDetail> detail(@PathVariable String slug,
                                         @AuthenticationPrincipal LoginUser user) {
        return Result.ok(questionBrowseService.detail(slug, user.getId()));
    }

    @GetMapping("/{slug}/neighbors")
    public Result<QuestionNeighbors> neighbors(@PathVariable String slug,
                                               @AuthenticationPrincipal LoginUser user) {
        return Result.ok(questionBrowseService.neighbors(slug, user.getId()));
    }

}
