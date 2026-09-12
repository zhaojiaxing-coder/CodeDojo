package com.codedojo.judge;

import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.codedojo.judge.engine.JudgeEngine;
import com.codedojo.judge.kafka.JudgeConstants;
import com.codedojo.judge.language.LanguageRegistry;
import com.codedojo.judge.model.CaseInput;
import com.codedojo.judge.model.JudgeReport;
import com.codedojo.judgecase.ReplayDecision;
import com.codedojo.mapper.JudgeCaseMapper;
import com.codedojo.mapper.QuestionMapper;
import com.codedojo.mapper.SubmissionMapper;
import com.codedojo.model.entity.judge.Submission;
import com.codedojo.model.entity.question.JudgeCase;
import com.codedojo.model.entity.question.Question;
import com.codedojo.model.enums.FailureReason;
import com.codedojo.model.enums.SubmissionStatus;
import com.codedojo.service.judge.impl.JudgeResultWriter;
import com.codedojo.service.question.JudgeCaseService;
import com.codedojo.service.question.QuestionService;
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

    public JudgeTaskProcessor(JudgeEngine judgeEngine, LanguageRegistry languageRegistry,
                              SubmissionMapper submissionMapper, JudgeCaseMapper judgeCaseMapper,
                              QuestionMapper questionMapper, QuestionService questionService,
                              JudgeResultWriter judgeResultWriter) {
        this.judgeEngine = judgeEngine;
        this.languageRegistry = languageRegistry;
        this.submissionMapper = submissionMapper;
        this.judgeCaseMapper = judgeCaseMapper;
        this.questionMapper = questionMapper;
        this.questionService = questionService;
        this.judgeResultWriter = judgeResultWriter;
    }

    public void process(Long submissionId) {
        Submission s = submissionMapper.selectById(submissionId);
        if (s == null || isTerminal(s)) {
            return;
        }
        String workerToken = UUID.randomUUID().toString();
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime leaseUntil = now.plusMinutes(LEASE_MINUTES);
        int claimed = submissionMapper.update(null, new UpdateWrapper<Submission>()
                .eq("id", submissionId)
                .and(w -> w.eq("status", JudgeConstants.STATUS_QUEUED)
                        .or(running -> running.eq("status", JudgeConstants.STATUS_RUNNING)
                                .and(expired -> expired.isNull("lease_until")
                                        .or().le("lease_until", now))))
                .set("status", JudgeConstants.STATUS_RUNNING)
                .set("worker_token", workerToken)
                .set("lease_until", leaseUntil));
        if (claimed == 0) {
            return;
        }

        s.setWorkerToken(workerToken);
        s.setLeaseUntil(leaseUntil);
        boolean persisted = false;
        try {
            Question q = questionMapper.selectById(s.getQuestionId());
            if (q == null) {
                finishWithoutCases(s, FailureReason.SYSTEM_ERROR, workerToken);
                return;
            }
            if (!ReplayDecision.CONVERT_OK.equals(q.getConvertStatus())) {
                finishWithoutCases(s, FailureReason.CONVERT_BROKEN, workerToken);
                return;
            }
            List<JudgeCase> cases = judgeCaseMapper.selectList(
                    JudgeCaseService.trustedCases(s.getQuestionId()));
            if (cases.isEmpty()) {
                finishWithoutCases(s, FailureReason.NO_TEST_CASE, workerToken);
                return;
            }
            List<CaseInput> inputs = cases.stream()
                    .map(c -> new CaseInput(c.getId(), c.getInputText(), c.getExpectedOutput()))
                    .toList();
            JudgeReport report = judgeEngine.judge(
                    languageRegistry.resolve(s.getLanguage()), s.getCode(), inputs);
            judgeResultWriter.persist(s, report, cases, workerToken);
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
    private void finishWithoutCases(Submission s, FailureReason reason, String workerToken) {
        s.setStatus(JudgeConstants.STATUS_DONE);
        s.setVerdict(null);
        s.setFailureReason(reason.name());
        s.setWorkerToken(null);
        s.setLeaseUntil(null);
        completeOwned(s, workerToken);
    }

    private void releaseClaim(Long submissionId, String workerToken) {
        submissionMapper.update(null, new UpdateWrapper<Submission>()
                .eq("id", submissionId)
                .eq("status", JudgeConstants.STATUS_RUNNING)
                .eq("worker_token", workerToken)
                .set("status", JudgeConstants.STATUS_QUEUED)
                .set("worker_token", null)
                .set("lease_until", null));
    }

    private void completeOwned(Submission s, String workerToken) {
        int updated = submissionMapper.update(null, new UpdateWrapper<Submission>()
                .eq("id", s.getId())
                .eq("status", JudgeConstants.STATUS_RUNNING)
                .eq("worker_token", workerToken)
                .set("status", s.getStatus())
                .set("verdict", s.getVerdict())
                .set("failure_reason", s.getFailureReason())
                .set("worker_token", null)
                .set("lease_until", null));
        if (updated != 1) {
            throw new IllegalStateException("判题租约已丢失：submission=" + s.getId());
        }
    }

    /**
     * 终态只由 status 决定。改造前 status 不合法时会退回去看 verdict 是不是 queued/running，
     * 那是「同一件事两个字段各说一遍」的产物；现在 status 是唯一来源。
     */
    private boolean isTerminal(Submission s) {
        if (!SubmissionStatus.isValid(s.getStatus())) {
            return false;
        }
        return !JudgeConstants.STATUS_QUEUED.equals(s.getStatus())
                && !JudgeConstants.STATUS_RUNNING.equals(s.getStatus());
    }
}
