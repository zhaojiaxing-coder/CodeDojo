package com.codedojo.question.submission.application;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.codedojo.common.BizException;
import com.codedojo.common.ErrorCode;
import com.codedojo.judge.model.CaseInput;
import com.codedojo.judge.engine.JudgeEngine;
import com.codedojo.judge.model.JudgeReport;
import com.codedojo.judge.language.LanguageRegistry;
import com.codedojo.judge.model.RunReport;
import com.codedojo.judge.JudgeInfrastructureException;
import com.codedojo.question.submission.worker.JudgeTaskDispatcher;
import com.codedojo.question.submission.worker.kafka.JudgeConstants;
import com.codedojo.question.submission.application.SubmissionService;
import com.codedojo.question.persistence.QuestionMapper;
import com.codedojo.question.persistence.SubmissionMapper;
import com.codedojo.question.persistence.SubmissionResultMapper;
import com.codedojo.question.persistence.JudgeCaseMapper;
import com.codedojo.question.submission.model.dto.CaseResult;
import com.codedojo.question.submission.model.dto.RunCaseResult;
import com.codedojo.question.submission.model.dto.RunResult;
import com.codedojo.question.submission.model.dto.SubmissionResultVO;
import com.codedojo.question.submission.model.dto.SubmissionVO;
import com.codedojo.question.model.entity.Question;
import com.codedojo.question.submission.model.entity.Submission;
import com.codedojo.question.submission.model.entity.SubmissionResult;
import com.codedojo.question.model.entity.JudgeCase;
import com.codedojo.question.model.enums.FailureReason;
import com.codedojo.question.model.enums.SubmissionStatus;
import com.codedojo.question.model.enums.Verdict;
import com.codedojo.question.judgecase.domain.ReplayDecision;
import com.codedojo.security.SecurityUtil;
import com.codedojo.question.judgecase.application.JudgeCaseService;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class SubmissionServiceImpl implements SubmissionService {

    private final QuestionMapper questionMapper;
    private final SubmissionMapper submissionMapper;
    private final SubmissionResultMapper submissionResultMapper;
    private final JudgeCaseMapper judgeCaseMapper;
    private final JudgeEngine judgeEngine;
    private final LanguageRegistry languageRegistry;
    private final JudgeTaskDispatcher judgeTaskDispatcher;

    public SubmissionServiceImpl(QuestionMapper questionMapper, SubmissionMapper submissionMapper,
                                 SubmissionResultMapper submissionResultMapper, JudgeCaseMapper judgeCaseMapper,
                                 JudgeEngine judgeEngine, LanguageRegistry languageRegistry,
                                 JudgeTaskDispatcher judgeTaskDispatcher) {
        this.questionMapper = questionMapper;
        this.submissionMapper = submissionMapper;
        this.submissionResultMapper = submissionResultMapper;
        this.judgeCaseMapper = judgeCaseMapper;
        this.judgeEngine = judgeEngine;
        this.languageRegistry = languageRegistry;
        this.judgeTaskDispatcher = judgeTaskDispatcher;
    }

    @Override
    public RunResult run(String slug, String code, String input, String language, String mode) {
        if ("official".equals(mode)) {
            return runOfficial(slug, code, language);
        }
        if (!"single".equals(mode)) {
            throw new BizException(ErrorCode.INVALID_PARAM, "运行模式只能是 official 或 single");
        }
        requireQuestion(slug);
        RunReport report = judgeEngine.run(languageRegistry.resolve(language), code, input == null ? "" : input);
        // 单输入调试没有期望输出可比对，跑通只能说明「跑通了」，因此是 "OK" 而非 Verdict.AC。
        // 前端对应类型 RunVerdict = 'OK' | Verdict（frontend/src/api/types.ts）。
        return runResult(report, List.of());
    }

    @Override
    public RunResult runOfficial(String slug, String code, String language) {
        Question question = requireQuestion(slug);
        List<JudgeCase> cases = judgeCaseMapper.selectList(new QueryWrapper<JudgeCase>()
                .eq("question_id", question.getId()).eq("source", "official").eq("enabled", 1).orderByAsc("id"));
        if (cases.isEmpty()) {
            // 不再静默降级为单输入模式：明确返回「暂无官方示例」
            return new RunResult(null, FailureReason.NO_TEST_CASE.name(), "",
                    "该题目暂无官方示例用例", 0, List.of());
        }
        List<CaseInput> inputs = cases.stream()
                .map(officialCase -> new CaseInput(officialCase.getId(), officialCase.getInputText(), officialCase.getExpectedOutput())).toList();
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
                // 与落库路径同一原则：结果必须按用例身份回挂，身份不明就不猜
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
        // 编译错误文本必须随 official 模式一起下发：原先这里不 setStderr，
        // 前端只拿到 verdict=CE 而拿不到任何编译信息，用户只看到一句红色「编译错误」。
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

    @Override
    public Long submit(String slug, String code, Long userId, String language) {
        SecurityUtil.requireLogin(userId);
        Question question = requireQuestion(slug);
        // ① 转换未通过校验的题目禁止判题
        if (!ReplayDecision.CONVERT_OK.equals(question.getConvertStatus())) {
            throw new BizException(ErrorCode.QUESTION_NOT_READY,
                    "题目转换校验未通过，暂不可提交（可在题目管理中对本题执行重新校验）");
        }
        // ② 语言在入口校验，避免坏任务进队列后在消费者里静默回退；统一存标准语言名
        var resolvedLanguage = languageRegistry.resolve(language);
        // ③ 没有任何可信用例的题目禁止判题（避免空用例被误判为 AC）
        Long trustedCount = judgeCaseMapper.selectCount(JudgeCaseService.trustedCases(question.getId()));
        if (trustedCount == null || trustedCount == 0) {
            throw new BizException(ErrorCode.QUESTION_NOT_READY, "题目暂无可用测试用例，等待补充后即可提交");
        }
        Submission submission = new Submission();
        submission.setUserId(userId);
        submission.setQuestionId(question.getId());
        submission.setCode(code);
        submission.setLanguage(resolvedLanguage.name());
        submission.setStatus(JudgeConstants.STATUS_QUEUED);
        submission.setVerdict(null);
        submission.setFailureReason(null);
        submissionMapper.insert(submission);
        judgeTaskDispatcher.dispatch(submission.getId());
        return submission.getId();
    }

    @Override
    public SubmissionVO getSubmission(Long id, Long userId) {
        Submission submission = submissionMapper.selectById(id);
        if (submission == null) {
            throw new BizException(ErrorCode.SUBMISSION_NOT_FOUND, "提交记录不存在");
        }
        // 归属校验：不是自己的提交，与不存在同等对待，避免暴露资源是否存在
        SecurityUtil.requireOwner(userId, submission.getUserId(), ErrorCode.SUBMISSION_NOT_FOUND, "提交记录不存在");
        Question question = questionMapper.selectById(submission.getQuestionId());
        return toVO(submission, question, true);
    }

    @Override
    public List<SubmissionVO> listSubmissions(String slug, Long userId) {
        SecurityUtil.requireLogin(userId);
        Question question = requireQuestion(slug);
        List<Submission> submissions = submissionMapper.selectList(new QueryWrapper<Submission>()
                .eq("user_id", userId).eq("question_id", question.getId()).orderByDesc("id"));
        List<SubmissionVO> submissionVOs = new ArrayList<>();
        for (Submission submission : submissions) {
            submissionVOs.add(toVO(submission, question, false));
        }
        return submissionVOs;
    }

    @Override
    public List<SubmissionVO> listAllSubmissions(Long userId) {
        SecurityUtil.requireLogin(userId);
        List<Submission> submissions = submissionMapper.selectList(new QueryWrapper<Submission>()
                .eq("user_id", userId).orderByDesc("id").last("limit 100"));
        // 一次把题目取回来：这里原本每行查一次、toVO 里再查一次（100 行上限 ⇒ 约 200 次查询）
        Map<Long, Question> questions = submissions.isEmpty() ? Map.of()
                : questionMapper.selectList(new QueryWrapper<Question>()
                                .in("id", submissions.stream().map(Submission::getQuestionId).distinct().toList()))
                        .stream().collect(Collectors.toMap(Question::getId, Function.identity()));
        List<SubmissionVO> submissionVOs = new ArrayList<>();
        for (Submission submission : submissions) {
            submissionVOs.add(toVO(submission, questions.get(submission.getQuestionId()), false));
        }
        return submissionVOs;
    }

    /**
     * 状态只由 status 列决定。改造前这里会在 status 不合法时回落到 verdict 去猜
     * 「是不是还在排队」，那是把状态与结果塞进同一个字段的后果；现在不再猜。
     */
    private String resolveStatus(String status) {
        return SubmissionStatus.isValid(status) ? status : JudgeConstants.STATUS_DONE;
    }

    private Question requireQuestion(String slug) {
        Question question = questionMapper.selectOne(new QueryWrapper<Question>().eq("slug", slug));
        if (question == null) {
            throw new BizException(ErrorCode.QUESTION_NOT_FOUND, "题目不存在");
        }
        return question;
    }

    private SubmissionVO toVO(Submission submission, Question question, boolean withResults) {
        SubmissionVO submissionVO = new SubmissionVO();
        submissionVO.setId(submission.getId());
        submissionVO.setQuestionId(submission.getQuestionId());
        // 列表页需要显示题目名称；题目由调用方查好传进来（详情页轮询时这里曾被重复查一次）
        submissionVO.setSlug(question == null ? null : question.getSlug());
        submissionVO.setQuestionTitle(question == null ? null : question.getTitle());
        submissionVO.setVerdict(submission.getVerdict());
        submissionVO.setFailureReason(submission.getFailureReason());
        submissionVO.setStatus(resolveStatus(submission.getStatus()));
        submissionVO.setTimeMs(submission.getTimeMs());
        submissionVO.setCreatedAt(submission.getCreatedAt());
        submissionVO.setCompileError(submission.getCompileError());
        if (withResults) {
            // 详情：完整代码 + 逐用例结果 + 统计
            submissionVO.setCode(submission.getCode());
            List<SubmissionResultVO> results = resultsOf(submission.getId());
            submissionVO.setResults(results);
            // 统计只认落库值：此前这里用「明细行数」重算，而明细因提前退出而少于用例数，
            // 于是同一个事实有了两个不同的数（接口 1/2 vs 落库 1/3）。
            submissionVO.setPassedCount(submission.getPassedCount());
            submissionVO.setTotalCount(submission.getTotalCount());
            submissionVO.setFailedCase(results.stream().filter(result -> !"AC".equals(result.getVerdict())).findFirst().orElse(null));
        } else {
            // 列表：不返回代码与明细（避免泄露与流量浪费）
            submissionVO.setResults(List.of());
        }
        return submissionVO;
    }

    private List<SubmissionResultVO> resultsOf(Long submissionId) {
        List<SubmissionResult> results = submissionResultMapper.selectList(
                new QueryWrapper<SubmissionResult>().eq("submission_id", submissionId).orderByAsc("id"));
        if (results.isEmpty()) {
            return List.of();
        }
        List<Long> judgeCaseIds = results.stream().map(SubmissionResult::getJudgeCaseId).distinct().toList();
        Map<Long, JudgeCase> caseMap = judgeCaseMapper.selectList(
                        new QueryWrapper<JudgeCase>().in("id", judgeCaseIds))
                .stream().collect(Collectors.toMap(JudgeCase::getId, Function.identity()));

        List<SubmissionResultVO> submissionResults = new ArrayList<>();
        for (SubmissionResult result : results) {
            SubmissionResultVO submissionResult = new SubmissionResultVO();
            submissionResult.setJudgeCaseId(result.getJudgeCaseId());
            submissionResult.setVerdict(result.getVerdict());
            submissionResult.setActualOutput(result.getActualOutput());
            submissionResult.setTimeMs(result.getTimeMs());
            JudgeCase judgeCase = caseMap.get(result.getJudgeCaseId());
            // 用例内容一律下发，来源只当标签用。
            //
            // 这里曾经反过来：非官方用例的 input/expected 被摘掉，理由是判题遇到第一个非 AC
            // 就返回，「改一处、提交一次」能把整套用例逐条拖出来。但那条防线真正的代价落在
            // 「只有 AI 用例、没有官方示例」的题目上——用户拿到的是一个没有题面、没有示例、
            // 也没有数据的空壳，「不给」在这里不等于「防住」，等于「这题没法做」。
            // 现在改为公开内容 + 标注来源，隐藏用例这个概念随之作废。
            //
            // judgeCase 为 null = 这条明细指向的用例已被删除（现网存在这种历史行）：来源无处可查，
            // 三个字段都留 null，由前端渲染成占位符而不是伪装成「这条用例是空的」。
            if (judgeCase != null) {
                submissionResult.setSource(judgeCase.getSource());
                submissionResult.setInput(judgeCase.getInputText());
                submissionResult.setExpected(judgeCase.getExpectedOutput());
            }
            submissionResults.add(submissionResult);
        }
        return submissionResults;
    }
}
