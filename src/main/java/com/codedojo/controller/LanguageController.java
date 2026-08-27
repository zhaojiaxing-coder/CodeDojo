package com.codedojo.controller;

import com.codedojo.common.Result;
import com.codedojo.judge.language.Language;
import com.codedojo.judge.language.LanguageRegistry;
import com.codedojo.model.dto.common.LanguageInfo;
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
    public Result<List<LanguageInfo>> list() {
        return Result.ok(languageRegistry.all().stream()
                .map(l -> new LanguageInfo(l.name(), l.template()))
                .toList());
    }
}
