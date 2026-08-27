package com.codedojo.service.judge;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.codedojo.common.BizException;
import com.codedojo.common.ErrorCode;
import com.codedojo.judge.model.CaseInput;
import com.codedojo.judge.engine.JudgeEngine;
import com.codedojo.judge.model.JudgeReport;
import com.codedojo.judge.language.LanguageRegistry;
import com.codedojo.judge.model.RunReport;
import com.codedojo.service.judge.JudgeManager;
import com.codedojo.mapper.QuestionMapper;
import com.codedojo.mapper.SubmissionMapper;
import com.codedojo.mapper.SubmissionResultMapper;
import com.codedojo.mapper.TestCaseMapper;
import com.codedojo.model.dto.judge.CaseResult;
import com.codedojo.model.dto.judge.RunCaseResult;
import com.codedojo.model.dto.judge.RunResult;
import com.codedojo.model.dto.judge.SubmissionResultVO;
import com.codedojo.model.dto.judge.SubmissionVO;
import com.codedojo.model.entity.question.Question;
import com.codedojo.model.entity.judge.Submission;
import com.codedojo.model.entity.judge.SubmissionResult;
import com.codedojo.model.entity.question.TestCase;
import com.codedojo.model.enums.Verdict;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class SubmissionService {

    private final QuestionMapper questionMapper;
    private final SubmissionMapper submissionMapper;
    private final SubmissionResultMapper submissionResultMapper;
    private final TestCaseMapper testCaseMapper;
    private final JudgeEngine judgeEngine;
    private final LanguageRegistry languageRegistry;
    private final JudgeManager judgeManager;

    public SubmissionService(QuestionMapper questionMapper, SubmissionMapper submissionMapper,
                             SubmissionResultMapper submissionResultMapper, TestCaseMapper testCaseMapper,
                             JudgeEngine judgeEngine, LanguageRegistry languageRegistry, JudgeManager judgeManager) {
        this.questionMapper = questionMapper;
        this.submissionMapper = submissionMapper;
        this.submissionResultMapper = submissionResultMapper;
        this.testCaseMapper = testCaseMapper;
        this.judgeEngine = judgeEngine;
        this.languageRegistry = languageRegistry;
        this.judgeManager = judgeManager;
    }

    public RunResult run(String slug, String code, String input, String language, String mode) {
        if ("official".equals(mode)) {
            return runOfficial(slug, code, language);
        }
        requireQuestion(slug);
        RunReport report = judgeEngine.run(languageRegistry.resolve(language), code, input == null ? "" : input);
        String verdict = report.getVerdict() == Verdict.AC ? "OK" : report.getVerdict().name();
        return new RunResult(verdict, report.getStdout(), report.getStderr(), report.getTimeMs(), List.of());
    }

    public RunResult runOfficial(String slug, String code, String language) {
        Question q = requireQuestion(slug);
        List<TestCase> cases = testCaseMapper.selectList(new QueryWrapper<TestCase>()
                .eq("question_id", q.getId()).eq("source", "official").eq("enabled", 1).orderByAsc("id"));
        if (cases.isEmpty()) {
            return run(slug, code, "", language, "single");
        }
        List<CaseInput> inputs = cases.stream()
                .map(c -> new CaseInput(c.getInputText(), c.getExpectedOutput())).toList();
        JudgeReport report = judgeEngine.judge(languageRegistry.resolve(language), code, inputs);
        List<RunCaseResult> caseResults = new ArrayList<>();
        List<CaseResult> results = report.getCases();
        for (int i = 0; i < results.size() && i < cases.size(); i++) {
            CaseResult cr = results.get(i);
            TestCase tc = cases.get(i);
            caseResults.add(new RunCaseResult(tc.getInputText(), tc.getExpectedOutput(),
                    cr.getActualOutput(), cr.getVerdict().name()));
        }
        RunResult rr = new RunResult();
        rr.setVerdict(report.getVerdict().name());
        rr.setTimeMs(results.stream().mapToLong(CaseResult::getTimeMs).max().orElse(0));
        rr.setCases(caseResults);
        return rr;
    }

    public Long submit(String slug, String code, Long userId, String language) {
        Question q = requireQuestion(slug);
        Submission s = new Submission();
        s.setUserId(userId);
        s.setQuestionId(q.getId());
        s.setCode(code);
        s.setLanguage(language);
        s.setVerdict(JudgeManager.STATUS_QUEUED);
        submissionMapper.insert(s);
        judgeManager.enqueue(s.getId());
        return s.getId();
    }

    public SubmissionVO getSubmission(Long id, Long userId) {
        Submission s = submissionMapper.selectById(id);
        if (s == null) {
            throw new BizException(ErrorCode.SUBMISSION_NOT_FOUND, "提交记录不存在");
        }
        Question q = questionMapper.selectById(s.getQuestionId());
        return toVO(s, q == null ? null : q.getSlug(), true);
    }

    public List<SubmissionVO> listSubmissions(String slug, Long userId) {
        Question q = requireQuestion(slug);
        List<Submission> subs = submissionMapper.selectList(new QueryWrapper<Submission>()
                .eq("user_id", userId).eq("question_id", q.getId()).orderByDesc("id"));
        List<SubmissionVO> vos = new ArrayList<>();
        for (Submission s : subs) {
            vos.add(toVO(s, q.getSlug(), false));
        }
        return vos;
    }

    public List<SubmissionVO> listAllSubmissions(Long userId) {
        List<Submission> subs = submissionMapper.selectList(new QueryWrapper<Submission>()
                .eq("user_id", userId).orderByDesc("id").last("limit 100"));
        List<SubmissionVO> vos = new ArrayList<>();
        for (Submission s : subs) {
            Question q = questionMapper.selectById(s.getQuestionId());
            vos.add(toVO(s, q == null ? null : q.getSlug(), false));
        }
        return vos;
    }

    private Question requireQuestion(String slug) {
        Question q = questionMapper.selectOne(new QueryWrapper<Question>().eq("slug", slug));
        if (q == null) {
            throw new BizException(ErrorCode.QUESTION_NOT_FOUND, "题目不存在");
        }
        return q;
    }

    private SubmissionVO toVO(Submission s, String slug, boolean withResults) {
        SubmissionVO vo = new SubmissionVO();
        vo.setId(s.getId());
        vo.setQuestionId(s.getQuestionId());
        vo.setSlug(slug);
        vo.setVerdict(s.getVerdict());
        vo.setStatus(statusOf(s.getVerdict()));
        vo.setTimeMs(s.getTimeMs());
        vo.setMemory(s.getMemory());
        vo.setCreatedAt(s.getCreatedAt());
        vo.setCode(s.getCode());
        vo.setResults(withResults ? resultsOf(s.getId()) : List.of());
        return vo;
    }

    private List<SubmissionResultVO> resultsOf(Long submissionId) {
        List<SubmissionResult> results = submissionResultMapper.selectList(
                new QueryWrapper<SubmissionResult>().eq("submission_id", submissionId).orderByAsc("id"));
        if (results.isEmpty()) {
            return List.of();
        }
        List<Long> testcaseIds = results.stream().map(SubmissionResult::getTestcaseId).distinct().toList();
        Map<Long, TestCase> caseMap = testCaseMapper.selectList(
                        new QueryWrapper<TestCase>().in("id", testcaseIds))
                .stream().collect(Collectors.toMap(TestCase::getId, Function.identity()));

        List<SubmissionResultVO> vos = new ArrayList<>();
        for (SubmissionResult r : results) {
            SubmissionResultVO v = new SubmissionResultVO();
            v.setTestcaseId(r.getTestcaseId());
            v.setVerdict(r.getVerdict());
            v.setActualOutput(r.getActualOutput());
            v.setTimeMs(r.getTimeMs());
            TestCase tc = caseMap.get(r.getTestcaseId());
            if (tc != null) {
                v.setInput(tc.getInputText());
                v.setExpected(tc.getExpectedOutput());
            }
            vos.add(v);
        }
        return vos;
    }

    public static String statusOf(String verdict) {
        if (JudgeManager.STATUS_QUEUED.equals(verdict)) {
            return JudgeManager.STATUS_QUEUED;
        }
        if (JudgeManager.STATUS_RUNNING.equals(verdict)) {
            return JudgeManager.STATUS_RUNNING;
        }
        return "done";
    }
}
