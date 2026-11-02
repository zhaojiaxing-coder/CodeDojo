package com.codedojo.question.submission.application;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.codedojo.common.BizException;
import com.codedojo.common.ErrorCode;
import com.codedojo.question.browse.application.QuestionLookupService;
import com.codedojo.question.model.entity.JudgeCase;
import com.codedojo.question.model.entity.Question;
import com.codedojo.question.model.enums.SubmissionStatus;
import com.codedojo.question.persistence.JudgeCaseMapper;
import com.codedojo.question.persistence.QuestionMapper;
import com.codedojo.question.persistence.SubmissionMapper;
import com.codedojo.question.persistence.SubmissionResultMapper;
import com.codedojo.question.submission.model.dto.SubmissionResultVO;
import com.codedojo.question.submission.model.dto.SubmissionVO;
import com.codedojo.question.submission.model.entity.Submission;
import com.codedojo.question.submission.model.entity.SubmissionResult;
import com.codedojo.security.SecurityUtil;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/** 提交历史与详情查询，只负责读模型和归属校验。 */
@Service
public class SubmissionQueryService {

    private final SubmissionMapper submissionMapper;
    private final SubmissionResultMapper submissionResultMapper;
    private final JudgeCaseMapper judgeCaseMapper;
    private final QuestionMapper questionMapper;
    private final QuestionLookupService questionLookupService;

    public SubmissionQueryService(SubmissionMapper submissionMapper,
                                  SubmissionResultMapper submissionResultMapper,
                                  JudgeCaseMapper judgeCaseMapper,
                                  QuestionMapper questionMapper,
                                  QuestionLookupService questionLookupService) {
        this.submissionMapper = submissionMapper;
        this.submissionResultMapper = submissionResultMapper;
        this.judgeCaseMapper = judgeCaseMapper;
        this.questionMapper = questionMapper;
        this.questionLookupService = questionLookupService;
    }

    public SubmissionVO getSubmission(Long id, Long userId) {
        Submission submission = submissionMapper.selectById(id);
        if (submission == null) {
            throw new BizException(ErrorCode.SUBMISSION_NOT_FOUND, "提交记录不存在");
        }
        SecurityUtil.requireOwner(userId, submission.getUserId(), ErrorCode.SUBMISSION_NOT_FOUND, "提交记录不存在");
        Question question = questionMapper.selectById(submission.getQuestionId());
        return toVO(submission, question, true);
    }

    public List<SubmissionVO> listSubmissions(String slug, Long userId) {
        SecurityUtil.requireLogin(userId);
        Question question = questionLookupService.requireQuestion(slug);
        List<Submission> submissions = submissionMapper.selectList(new QueryWrapper<Submission>()
                .eq("user_id", userId).eq("question_id", question.getId()).orderByDesc("id"));
        List<SubmissionVO> submissionVOs = new ArrayList<>();
        for (Submission submission : submissions) {
            submissionVOs.add(toVO(submission, question, false));
        }
        return submissionVOs;
    }

    public List<SubmissionVO> listAllSubmissions(Long userId) {
        SecurityUtil.requireLogin(userId);
        List<Submission> submissions = submissionMapper.selectList(new QueryWrapper<Submission>()
                .eq("user_id", userId).orderByDesc("id").last("limit 100"));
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

    private String resolveStatus(String status) {
        return SubmissionStatus.isValid(status) ? status : SubmissionStatus.DONE.value;
    }

    private SubmissionVO toVO(Submission submission, Question question, boolean withResults) {
        SubmissionVO submissionVO = new SubmissionVO();
        submissionVO.setId(submission.getId());
        submissionVO.setQuestionId(submission.getQuestionId());
        submissionVO.setSlug(question == null ? null : question.getSlug());
        submissionVO.setQuestionTitle(question == null ? null : question.getTitle());
        submissionVO.setVerdict(submission.getVerdict());
        submissionVO.setFailureReason(submission.getFailureReason());
        submissionVO.setStatus(resolveStatus(submission.getStatus()));
        submissionVO.setTimeMs(submission.getTimeMs());
        submissionVO.setCreatedAt(submission.getCreatedAt());
        submissionVO.setCompileError(submission.getCompileError());
        if (withResults) {
            submissionVO.setCode(submission.getCode());
            List<SubmissionResultVO> results = resultsOf(submission.getId());
            submissionVO.setResults(results);
            submissionVO.setPassedCount(submission.getPassedCount());
            submissionVO.setTotalCount(submission.getTotalCount());
            submissionVO.setFailedCase(results.stream()
                    .filter(result -> !"AC".equals(result.getVerdict()))
                    .findFirst().orElse(null));
        } else {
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
