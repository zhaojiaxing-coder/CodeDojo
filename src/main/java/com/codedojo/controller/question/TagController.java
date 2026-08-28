package com.codedojo.controller.question;

import com.codedojo.common.Result;
import com.codedojo.model.dto.question.TagVO;
import com.codedojo.service.question.QuestionService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/tags")
public class TagController {

    private final QuestionService questionService;

    public TagController(QuestionService questionService) {
        this.questionService = questionService;
    }

    @GetMapping
    public Result<TagVO[]> list() {
        return Result.ok(questionService.listTags());
    }
}
