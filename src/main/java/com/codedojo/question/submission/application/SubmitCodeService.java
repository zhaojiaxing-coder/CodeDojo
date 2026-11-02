package com.codedojo.question.submission.application;

import com.codedojo.common.BizException;
import com.codedojo.common.ErrorCode;
import com.codedojo.judge.language.Language;
import com.codedojo.judge.language.LanguageRegistry;
import com.codedojo.question.browse.application.QuestionLookupService;
import com.codedojo.question.judgecase.application.JudgeCaseService;
import com.codedojo.question.judgecase.domain.ReplayDecision;
import com.codedojo.question.model.entity.Question;
import com.codedojo.question.model.enums.SubmissionStatus;
import com.codedojo.question.persistence.JudgeCaseMapper;
import com.codedojo.question.persistence.SubmissionMapper;
import com.codedojo.question.submission.model.entity.Submission;
import com.codedojo.question.submission.worker.JudgeTaskDispatcher;
import com.codedojo.security.SecurityUtil;
import org.springframework.stereotype.Service;

/** 创建异步提交并把任务交给已配置的 dispatcher。 */
@Service
public class SubmitCodeService {

    private final QuestionLookupService questionLookupService;
    private final SubmissionMapper submissionMapper;
    private final JudgeCaseMapper judgeCaseMapper;
    private final LanguageRegistry languageRegistry;
    private final JudgeTaskDispatcher judgeTaskDispatcher;

    public SubmitCodeService(QuestionLookupService questionLookupService, SubmissionMapper submissionMapper,
                             JudgeCaseMapper judgeCaseMapper, LanguageRegistry languageRegistry,
                             JudgeTaskDispatcher judgeTaskDispatcher) {
        this.questionLookupService = questionLookupService;
        this.submissionMapper = submissionMapper;
        this.judgeCaseMapper = judgeCaseMapper;
        this.languageRegistry = languageRegistry;
        this.judgeTaskDispatcher = judgeTaskDispatcher;
    }

    public Long submit(String slug, String code, Long userId, String language) {
        SecurityUtil.requireLogin(userId);
        Question question = questionLookupService.requireQuestion(slug);
        if (!ReplayDecision.CONVERT_OK.equals(question.getConvertStatus())) {
            throw new BizException(ErrorCode.QUESTION_NOT_READY,
                    "题目转换校验未通过，暂不可提交（可在题目管理中对本题执行重新校验）");
        }
        Language resolvedLanguage = languageRegistry.resolve(language);
        Long trustedCount = judgeCaseMapper.selectCount(JudgeCaseService.trustedCases(question.getId()));
        if (trustedCount == null || trustedCount == 0) {
            throw new BizException(ErrorCode.QUESTION_NOT_READY, "题目暂无可用测试用例，等待补充后即可提交");
        }

        Submission submission = new Submission();
        submission.setUserId(userId);
        submission.setQuestionId(question.getId());
        submission.setCode(code);
        submission.setLanguage(resolvedLanguage.name());
        submission.setStatus(SubmissionStatus.QUEUED.value);
        submissionMapper.insert(submission);
        judgeTaskDispatcher.dispatch(submission.getId());
        return submission.getId();
    }
}
