package com.codedojo.controller;

import com.codedojo.common.Result;
import com.codedojo.model.dto.TagVO;
import com.codedojo.service.QuestionService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/tags")
public class TagController {

    private final QuestionService questionService;

    public TagController(QuestionService questionService) {
        this.questionService = questionService;
    }

    @GetMapping
    public Result<List<TagVO>> list() {
        return Result.ok(questionService.listTags());
    }
}
