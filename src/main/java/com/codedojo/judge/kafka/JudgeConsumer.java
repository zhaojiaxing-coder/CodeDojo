package com.codedojo.judge.kafka;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.codedojo.judge.model.CaseInput;
import com.codedojo.judge.engine.JudgeEngine;
import com.codedojo.judge.model.JudgeReport;
import com.codedojo.judge.language.LanguageRegistry;
import com.codedojo.judgecase.ReplayValidator;
import com.codedojo.mapper.JudgeCaseMapper;
import com.codedojo.mapper.QuestionMapper;
import com.codedojo.mapper.SubmissionMapper;
import com.codedojo.model.entity.judge.Submission;
import com.codedojo.model.entity.question.JudgeCase;
import com.codedojo.model.entity.question.Question;
import com.codedojo.model.enums.SubmissionStatus;
import com.codedojo.model.enums.Verdict;
import com.codedojo.service.judge.impl.JudgeResultWriter;
import com.codedojo.service.question.JudgeCaseService;
import com.codedojo.service.question.QuestionService;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.Acknowledgment;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 判题任务消费者（消费组 judge-workers，2 并发 = 2 分区）。
 *
 * 幂等消费（以 DB 为唯一真相）：
 * 1. 按 submissionId 重查 DB；
 * 2. 已是终态（status 非 queued/running）则直接跳过；
 * 3. 原子抢占：UPDATE submission SET status='running' WHERE id=? AND status='queued'，
 *    0 行说明已被认领或已终态 → 跳过（重复消息只判一次）；
 * 4. 判题结果（明细 + 终态 + 题目状态）单事务写库成功后再手动提交 offset。
 */
@Slf4j
@Component
public class JudgeConsumer {

    private final JudgeEngine judgeEngine;
    private final LanguageRegistry languageRegistry;
    private final SubmissionMapper submissionMapper;
    private final JudgeCaseMapper judgeCaseMapper;
    private final QuestionMapper questionMapper;
    private final QuestionService questionService;
    private final JudgeResultWriter judgeResultWriter;
    private final ObjectMapper objectMapper;

    public JudgeConsumer(JudgeEngine judgeEngine, LanguageRegistry languageRegistry,
                         SubmissionMapper submissionMapper, JudgeCaseMapper judgeCaseMapper,
                         QuestionMapper questionMapper, QuestionService questionService,
                         JudgeResultWriter judgeResultWriter, ObjectMapper objectMapper) {
        this.judgeEngine = judgeEngine;
        this.languageRegistry = languageRegistry;
        this.submissionMapper = submissionMapper;
        this.judgeCaseMapper = judgeCaseMapper;
        this.questionMapper = questionMapper;
        this.questionService = questionService;
        this.judgeResultWriter = judgeResultWriter;
        this.objectMapper = objectMapper;
    }

    @KafkaListener(topics = JudgeConstants.TOPIC_JUDGE_JOBS, groupId = JudgeConstants.GROUP_JUDGE_WORKERS)
    public void onMessage(String message, Acknowledgment ack) {
        try {
            JudgeJobMessage job = objectMapper.readValue(message, JudgeJobMessage.class);
            process(job.getSubmissionId());
        } catch (Exception e) {
            // 基础设施/反序列化异常：抛给 DefaultErrorHandler 重试 3 次后跳过
            log.error("judge job consume failed: {}", message, e);
            throw new RuntimeException("judge job consume failed: " + message, e);
        }
        ack.acknowledge();
    }

    private void process(Long submissionId) {
        Submission s = submissionMapper.selectById(submissionId);
        if (s == null) {
            log.warn("submission not found, skip: {}", submissionId);
            return;
        }
        // 终态跳过（重复消息只判一次）
        if (isTerminal(s)) {
            log.debug("submission already terminal ({}), skip: {}", s.getStatus(), submissionId);
            return;
        }
        // 原子抢占：queued → running；0 行 = 已被其他消费者认领或已终态
        int claimed = submissionMapper.update(null, new LambdaUpdateWrapper<Submission>()
                .eq(Submission::getId, submissionId)
                .eq(Submission::getStatus, JudgeConstants.STATUS_QUEUED)
                .set(Submission::getStatus, JudgeConstants.STATUS_RUNNING));
        if (claimed == 0) {
            log.debug("claim failed (already claimed or terminal), skip: {}", submissionId);
            return;
        }
        boolean persisted = false;
        try {
            // 题目转换状态兜底（正常入口已拦截，这里防旧队列/重扫消息）
            Question q = questionMapper.selectById(s.getQuestionId());
            if (q == null || !ReplayValidator.CONVERT_OK.equals(q.getConvertStatus())) {
                s.setStatus(JudgeConstants.STATUS_DONE);
                s.setVerdict(Verdict.CONVERT_BROKEN.name());
                submissionMapper.updateById(s);
                return;
            }
            // 只允许可信用例参与判题（official / consensus / approved）
            List<JudgeCase> cases = judgeCaseMapper.selectList(JudgeCaseService.trustedCases(s.getQuestionId()));
            if (cases.isEmpty()) {
                s.setStatus(JudgeConstants.STATUS_DONE);
                s.setVerdict(Verdict.NO_TEST_CASE.name());
                submissionMapper.updateById(s);
                return;
            }
            List<CaseInput> inputs = cases.stream()
                    .map(c -> new CaseInput(c.getInputText(), c.getExpectedOutput()))
                    .toList();

            JudgeReport report = judgeEngine.judge(languageRegistry.resolve(s.getLanguage()), s.getCode(), inputs);

            // 单事务写库：用例明细 + 提交终态 + 题目状态
            judgeResultWriter.persist(s, report, cases);
            persisted = true;
            // 状态可能变化（todo→solved），事务提交成功后再失效题目缓存
            questionService.evictAll();
        } catch (Exception e) {
            if (!persisted) {
                log.error("judge failed: submissionId={}", submissionId, e);
                s.setStatus(JudgeConstants.STATUS_DONE);
                s.setVerdict(Verdict.SYSTEM_ERROR.name());
                submissionMapper.updateById(s);
            } else {
                // 落库已成功，仅缓存失效失败：不影响判题结果
                log.error("cache evict failed after judge: submissionId={}", submissionId, e);
            }
        }
    }

    private boolean isTerminal(Submission s) {
        if (SubmissionStatus.isValid(s.getStatus())) {
            return !JudgeConstants.STATUS_QUEUED.equals(s.getStatus())
                    && !JudgeConstants.STATUS_RUNNING.equals(s.getStatus());
        }
        // 兼容老数据：status 未拆分前，queued/running 曾经写在 verdict 里
        String verdict = s.getVerdict();
        return verdict != null
                && !JudgeConstants.STATUS_QUEUED.equals(verdict)
                && !JudgeConstants.STATUS_RUNNING.equals(verdict);
    }
}
