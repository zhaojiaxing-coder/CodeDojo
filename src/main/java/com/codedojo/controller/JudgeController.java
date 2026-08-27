package com.codedojo.controller;

import com.codedojo.common.Result;
import com.codedojo.judge.model.JudgeReport;
import com.codedojo.model.dto.SubmitRequest;
import com.codedojo.service.JudgeService;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
public class JudgeController {

    private final JudgeService judgeService;

    public JudgeController(JudgeService judgeService) {
        this.judgeService = judgeService;
    }

    @PostMapping("/judge")
    public Result<JudgeReport> judge(@RequestBody SubmitRequest req) {
        return Result.ok(judgeService.judge(req.getQuestionSlug(), req.getCode()));
    }
}
