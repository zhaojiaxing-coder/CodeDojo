package com.codedojo.question.submission.worker;

import com.codedojo.judge.engine.JudgeEngine;
import com.codedojo.judge.language.LanguageRegistry;
import com.codedojo.judge.model.CaseInput;
import com.codedojo.judge.model.JudgeReport;
import com.codedojo.question.judgecase.domain.ReplayDecision;
import com.codedojo.question.persistence.JudgeCaseMapper;
import com.codedojo.question.persistence.QuestionMapper;
import com.codedojo.question.persistence.SubmissionMapper;
import com.codedojo.question.submission.model.entity.Submission;
import com.codedojo.question.model.entity.JudgeCase;
import com.codedojo.question.model.entity.Question;
import com.codedojo.question.model.enums.FailureReason;
import com.codedojo.question.model.enums.SubmissionStatus;
import com.codedojo.question.submission.lifecycle.SubmissionLifecycle;
import com.codedojo.question.submission.result.JudgeResultWriter;
import com.codedojo.question.judgecase.application.JudgeCaseService;
import com.codedojo.question.browse.application.QuestionService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.List;
import java.time.LocalDateTime;
import java.util.UUID;

/** 共享判题任务处理逻辑，避免 local/deploy 两套行为漂移。 */
@Slf4j
@Component
public class JudgeTaskProcessor {
    private static final long LEASE_MINUTES = 5;
    private final JudgeEngine judgeEngine;
    private final LanguageRegistry languageRegistry;
    private final SubmissionMapper submissionMapper;
    private final JudgeCaseMapper judgeCaseMapper;
    private final QuestionMapper questionMapper;
    private final QuestionService questionService;
    private final JudgeResultWriter judgeResultWriter;
    private final SubmissionLifecycle submissionLifecycle;

    public JudgeTaskProcessor(JudgeEngine judgeEngine, LanguageRegistry languageRegistry,
                              SubmissionMapper submissionMapper, JudgeCaseMapper judgeCaseMapper,
                              QuestionMapper questionMapper, QuestionService questionService,
                              JudgeResultWriter judgeResultWriter,
                              SubmissionLifecycle submissionLifecycle) {
        this.judgeEngine = judgeEngine;
        this.languageRegistry = languageRegistry;
        this.submissionMapper = submissionMapper;
        this.judgeCaseMapper = judgeCaseMapper;
        this.questionMapper = questionMapper;
        this.questionService = questionService;
        this.judgeResultWriter = judgeResultWriter;
        this.submissionLifecycle = submissionLifecycle;
    }

    public void process(Long submissionId) {
        Submission submission = submissionMapper.selectById(submissionId);
        if (submission == null || isTerminal(submission)) {
            return;
        }
        String workerToken = UUID.randomUUID().toString();
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime leaseUntil = now.plusMinutes(LEASE_MINUTES);
        if (!submissionLifecycle.claim(submissionId, workerToken, leaseUntil)) {
            return;
        }

        submission.setWorkerToken(workerToken);
        submission.setLeaseUntil(leaseUntil);
        boolean persisted = false;
        try {
            Question question = questionMapper.selectById(submission.getQuestionId());
            if (question == null) {
                finishWithoutCases(submission, FailureReason.SYSTEM_ERROR, workerToken);
                return;
            }
            if (!ReplayDecision.CONVERT_OK.equals(question.getConvertStatus())) {
                finishWithoutCases(submission, FailureReason.CONVERT_BROKEN, workerToken);
                return;
            }
            List<JudgeCase> cases = judgeCaseMapper.selectList(
                    JudgeCaseService.trustedCases(submission.getQuestionId()));
            if (cases.isEmpty()) {
                finishWithoutCases(submission, FailureReason.NO_TEST_CASE, workerToken);
                return;
            }
            List<CaseInput> inputs = cases.stream()
                    .map(judgeCase -> new CaseInput(judgeCase.getId(), judgeCase.getInputText(), judgeCase.getExpectedOutput()))
                    .toList();
            JudgeReport report = judgeEngine.judge(
                    languageRegistry.resolve(submission.getLanguage()), submission.getCode(), inputs);
            judgeResultWriter.persist(submission, report, cases, workerToken);
            persisted = true;
            questionService.evictAll();
        } catch (Exception e) {
            if (!persisted) {
                log.error("judge failed: submissionId={}", submissionId, e);
                releaseClaim(submissionId, workerToken);
            } else {
                log.error("cache evict failed after judge: submissionId={}", submissionId, e);
                return;
            }
            // 保留 queued，让 Kafka 的 DefaultErrorHandler 或本地 dispatcher 重试；
            // 不把一次基础设施抖动写成用户可见的终态。
            throw new IllegalStateException("judge task failed: submissionId=" + submissionId, e);
        }
    }

    /** 平台侧没跑成：只写 failure_reason，verdict 保持为空（两者互斥）。 */
    private void finishWithoutCases(Submission submission, FailureReason reason, String workerToken) {
        if (!submissionLifecycle.completeOwnedFailure(submission.getId(), workerToken, reason)) {
            throw new IllegalStateException("判题租约已丢失：submission=" + submission.getId());
        }
    }

    private void releaseClaim(Long submissionId, String workerToken) {
        submissionLifecycle.release(submissionId, workerToken);
    }

    /**
     * 终态只由 status 决定。改造前 status 不合法时会退回去看 verdict 是不是 queued/running，
     * 那是「同一件事两个字段各说一遍」的产物；现在 status 是唯一来源。
     */
    private boolean isTerminal(Submission submission) {
        return SubmissionStatus.isTerminal(submission.getStatus());
    }
}
