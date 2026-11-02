package com.codedojo.question.browse.api;

import com.codedojo.common.Result;
import com.codedojo.common.RateLimit;
import com.codedojo.common.model.PageResult;
import com.codedojo.question.browse.model.dto.QuestionDetailVO;
import com.codedojo.question.browse.model.dto.QuestionListItemVO;
import com.codedojo.question.browse.model.dto.QuestionNeighborsVO;
import com.codedojo.question.browse.model.dto.QuestionQueryRequest;
import com.codedojo.security.AuthenticatedPrincipal;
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
    public Result<PageResult<QuestionListItemVO>> list(@Valid QuestionQueryRequest query,
                                                     @AuthenticationPrincipal AuthenticatedPrincipal user) {
        return Result.ok(questionBrowseService.page(query, user.getId()));
    }

    @GetMapping("/random")
    public Result<QuestionDetailVO> random(@RequestParam(required = false) Integer difficulty,
                                         @RequestParam(required = false) String tag,
                                         @RequestParam(required = false) String status,
                                         @AuthenticationPrincipal AuthenticatedPrincipal user) {
        return Result.ok(questionBrowseService.random(difficulty, tag, status, user.getId()));
    }

    @GetMapping("/{slug}")
    public Result<QuestionDetailVO> detail(@PathVariable String slug,
                                         @AuthenticationPrincipal AuthenticatedPrincipal user) {
        return Result.ok(questionBrowseService.detail(slug, user.getId()));
    }

    @GetMapping("/{slug}/neighbors")
    public Result<QuestionNeighborsVO> neighbors(@PathVariable String slug,
                                               @AuthenticationPrincipal AuthenticatedPrincipal user) {
        return Result.ok(questionBrowseService.neighbors(slug, user.getId()));
    }

}
