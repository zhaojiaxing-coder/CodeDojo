package com.codedojo.question.submission.api;

import com.codedojo.common.Result;
import com.codedojo.judge.language.LanguageRegistry;
import com.codedojo.question.submission.model.dto.LanguageVO;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/languages")
public class LanguageController {

    private final LanguageRegistry languageRegistry;

    public LanguageController(LanguageRegistry languageRegistry) {
        this.languageRegistry = languageRegistry;
    }

    @GetMapping
    public Result<List<LanguageVO>> list() {
        return Result.ok(languageRegistry.all().stream()
                .map(language -> new LanguageVO(language.name(), language.template()))
                .toList());
    }
}
