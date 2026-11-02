package com.codedojo.question.browse.api;

import com.codedojo.common.Result;
import com.codedojo.question.browse.model.dto.TagVO;
import com.codedojo.question.browse.application.QuestionBrowseService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/tags")
public class TagController {

    private final QuestionBrowseService questionBrowseService;

    public TagController(QuestionBrowseService questionBrowseService) {
        this.questionBrowseService = questionBrowseService;
    }

    @GetMapping
    public Result<TagVO[]> list() {
        return Result.ok(questionBrowseService.listTags());
    }
}
