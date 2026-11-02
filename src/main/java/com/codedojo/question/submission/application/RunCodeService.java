package com.codedojo.question.submission.application;

import com.codedojo.common.BizException;
import com.codedojo.common.ErrorCode;
import com.codedojo.judge.JudgeInfrastructureException;
import com.codedojo.judge.engine.JudgeEngine;
import com.codedojo.judge.language.LanguageRegistry;
import com.codedojo.judge.model.CaseInput;
import com.codedojo.judge.model.JudgeReport;
import com.codedojo.judge.model.RunReport;
import com.codedojo.question.browse.application.QuestionLookupService;
import com.codedojo.question.judgecase.application.JudgeCaseService;
import com.codedojo.question.model.entity.JudgeCase;
import com.codedojo.question.model.entity.Question;
import com.codedojo.question.model.enums.FailureReason;
import com.codedojo.question.persistence.JudgeCaseMapper;
import com.codedojo.question.submission.model.dto.CaseResult;
import com.codedojo.question.submission.model.dto.RunCaseResult;
import com.codedojo.question.submission.model.dto.RunResult;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/** 同步运行代码：用于单输入调试和官方示例试跑，不创建提交记录。 */
@Service
public class RunCodeService {

    private final QuestionLookupService questionLookupService;
    private final JudgeCaseMapper judgeCaseMapper;
    private final JudgeEngine judgeEngine;
    private final LanguageRegistry languageRegistry;

    public RunCodeService(QuestionLookupService questionLookupService, JudgeCaseMapper judgeCaseMapper,
                          JudgeEngine judgeEngine, LanguageRegistry languageRegistry) {
        this.questionLookupService = questionLookupService;
        this.judgeCaseMapper = judgeCaseMapper;
        this.judgeEngine = judgeEngine;
        this.languageRegistry = languageRegistry;
    }

    public RunResult run(String slug, String code, String input, String language, String mode) {
        if ("official".equals(mode)) {
            return runOfficial(slug, code, language);
        }
        if (!"single".equals(mode)) {
            throw new BizException(ErrorCode.INVALID_PARAM, "运行模式只能是 official 或 single");
        }
        questionLookupService.requireQuestion(slug);
        RunReport report = judgeEngine.run(languageRegistry.resolve(language), code, input == null ? "" : input);
        return runResult(report, List.of());
    }

    public RunResult runOfficial(String slug, String code, String language) {
        Question question = questionLookupService.requireQuestion(slug);
        List<JudgeCase> cases = judgeCaseMapper.selectList(
                JudgeCaseService.publicCases(question.getId()).orderByAsc("id"));
        if (cases.isEmpty()) {
            return new RunResult(null, FailureReason.NO_TEST_CASE.name(), "",
                    "该题目暂无官方示例用例", 0, List.of());
        }
        List<CaseInput> inputs = cases.stream()
                .map(officialCase -> new CaseInput(
                        officialCase.getId(), officialCase.getInputText(), officialCase.getExpectedOutput()))
                .toList();
        JudgeReport report;
        try {
            report = judgeEngine.judge(languageRegistry.resolve(language), code, inputs);
        } catch (JudgeInfrastructureException e) {
            return new RunResult(null, FailureReason.SYSTEM_ERROR.name(), "", e.getMessage(), 0, List.of());
        }
        Map<Long, JudgeCase> caseById = cases.stream()
                .collect(Collectors.toMap(JudgeCase::getId, Function.identity()));
        List<RunCaseResult> caseResults = new ArrayList<>();
        List<CaseResult> results = report.cases();
        for (CaseResult caseResult : results) {
            JudgeCase judgeCase = caseById.get(caseResult.getJudgeCaseId());
            if (judgeCase == null) {
                throw new BizException(ErrorCode.SYSTEM_ERROR, "判题结果与用例对不上，请重试");
            }
            caseResults.add(new RunCaseResult(judgeCase.getInputText(), judgeCase.getExpectedOutput(),
                    caseResult.getActualOutput(), caseResult.getVerdict().name()));
        }
        RunResult runResult = new RunResult();
        runResult.setVerdict(report.verdict() == null ? null : report.verdict().name());
        runResult.setFailureReason(report.failureReason() == null ? null : report.failureReason().name());
        runResult.setTimeMs(results.stream().mapToLong(CaseResult::getTimeMs).max().orElse(0));
        runResult.setCases(caseResults);
        runResult.setStderr(report.compileError());
        return runResult;
    }

    private RunResult runResult(RunReport report, List<RunCaseResult> cases) {
        RunResult result = new RunResult();
        result.setVerdict(report.failureReason() == null ? report.displayVerdict() : null);
        result.setFailureReason(report.failureReason() == null ? null : report.failureReason().name());
        result.setStdout(report.stdout());
        result.setStderr(report.stderr());
        result.setTimeMs(report.timeMs());
        result.setCases(cases);
        return result;
    }
}
