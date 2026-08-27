package com.codedojo.controller;

import com.codedojo.common.Result;
import com.codedojo.model.dto.PageResult;
import com.codedojo.model.dto.QuestionDetail;
import com.codedojo.model.dto.QuestionListItem;
import com.codedojo.model.dto.QuestionQuery;
import com.codedojo.security.LoginUser;
import com.codedojo.service.QuestionService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/questions")
public class QuestionController {

    private final QuestionService questionService;

    public QuestionController(QuestionService questionService) {
        this.questionService = questionService;
    }

    @GetMapping
    public Result<PageResult<QuestionListItem>> list(QuestionQuery query,
                                                     @AuthenticationPrincipal LoginUser user) {
        return Result.ok(questionService.page(query, user == null ? null : user.getId()));
    }

    @GetMapping("/{slug}")
    public Result<QuestionDetail> detail(@PathVariable String slug,
                                         @AuthenticationPrincipal LoginUser user) {
        return Result.ok(questionService.detail(slug, user == null ? null : user.getId()));
    }
}
