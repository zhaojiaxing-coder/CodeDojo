package com.codedojo.judge.kafka;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.codedojo.judge.model.CaseInput;
import com.codedojo.judge.engine.JudgeEngine;
import com.codedojo.judge.model.JudgeReport;
import com.codedojo.judge.language.LanguageRegistry;
import com.codedojo.mapper.JudgeCaseMapper;
import com.codedojo.mapper.QuestionStatusMapper;
import com.codedojo.mapper.SubmissionMapper;
import com.codedojo.mapper.SubmissionResultMapper;
import com.codedojo.model.dto.judge.CaseResult;
import com.codedojo.model.entity.judge.Submission;
import com.codedojo.model.entity.judge.SubmissionResult;
import com.codedojo.model.entity.question.JudgeCase;
import com.codedojo.model.entity.question.QuestionStatus;
import com.codedojo.model.enums.QuestionStatusType;
import com.codedojo.model.enums.Verdict;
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
 * 核心学习点——幂等消费：
 * Kafka 是至少一次投递，消息可能重复。消费端以 DB 为唯一真相：
 * 1. 按 submissionId 重查 DB；
 * 2. 已是终态（非 queued/running）则直接跳过；
 * 3. 判题结果写库成功后再手动提交 offset。
 */
@Slf4j
@Component
public class JudgeConsumer {

    private final JudgeEngine judgeEngine;
    private final LanguageRegistry languageRegistry;
    private final SubmissionMapper submissionMapper;
    private final SubmissionResultMapper submissionResultMapper;
    private final JudgeCaseMapper judgeCaseMapper;
    private final QuestionStatusMapper questionStatusMapper;
    private final QuestionService questionService;
    private final ObjectMapper objectMapper;

    public JudgeConsumer(JudgeEngine judgeEngine, LanguageRegistry languageRegistry,
                         SubmissionMapper submissionMapper, SubmissionResultMapper submissionResultMapper,
                         JudgeCaseMapper judgeCaseMapper, QuestionStatusMapper questionStatusMapper,
                         QuestionService questionService, ObjectMapper objectMapper) {
        this.judgeEngine = judgeEngine;
        this.languageRegistry = languageRegistry;
        this.submissionMapper = submissionMapper;
        this.submissionResultMapper = submissionResultMapper;
        this.judgeCaseMapper = judgeCaseMapper;
        this.questionStatusMapper = questionStatusMapper;
        this.questionService = questionService;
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
        // 幂等：终态跳过（重复消息只判一次）
        if (isTerminal(s.getVerdict())) {
            log.debug("submission already terminal ({}), skip: {}", s.getVerdict(), submissionId);
            return;
        }
        s.setVerdict(JudgeConstants.STATUS_RUNNING);
        submissionMapper.updateById(s);

        try {
            List<JudgeCase> cases = judgeCaseMapper.selectList(
                    new QueryWrapper<JudgeCase>().eq("question_id", s.getQuestionId()).eq("enabled", 1));
            List<CaseInput> inputs = cases.stream()
                    .map(c -> new CaseInput(c.getInputText(), c.getExpectedOutput()))
                    .toList();

            JudgeReport report = judgeEngine.judge(languageRegistry.resolve(s.getLanguage()), s.getCode(), inputs);

            List<CaseResult> caseResults = report.getCases();
            for (int i = 0; i < caseResults.size() && i < cases.size(); i++) {
                CaseResult cr = caseResults.get(i);
                SubmissionResult sr = new SubmissionResult();
                sr.setSubmissionId(s.getId());
                sr.setJudgeCaseId(cases.get(i).getId());
                sr.setVerdict(cr.getVerdict().name());
                sr.setActualOutput(cr.getActualOutput());
                sr.setTimeMs(cr.getTimeMs());
                submissionResultMapper.insert(sr);
            }

            long maxMs = caseResults.stream().mapToLong(CaseResult::getTimeMs).max().orElse(0);
            s.setVerdict(report.getVerdict().name());
            s.setTimeMs(maxMs);
            submissionMapper.updateById(s);
            updateQuestionStatus(s.getUserId(), s.getQuestionId(), s.getId(), report.getVerdict());
            // 状态可能变化（todo→solved），失效题目缓存
            questionService.evictAll();
        } catch (Exception e) {
            log.error("judge failed: submissionId={}", submissionId, e);
            s.setVerdict(Verdict.SYSTEM_ERROR.name());
            submissionMapper.updateById(s);
        }
    }

    private boolean isTerminal(String verdict) {
        return verdict != null
                && !JudgeConstants.STATUS_QUEUED.equals(verdict)
                && !JudgeConstants.STATUS_RUNNING.equals(verdict);
    }

    private void updateQuestionStatus(Long userId, Long questionId, Long submissionId, Verdict verdict) {
        if (userId == null) {
            return;
        }
        QuestionStatus st = questionStatusMapper.selectOne(new QueryWrapper<QuestionStatus>()
                .eq("user_id", userId).eq("question_id", questionId));
        String target = verdict == Verdict.AC
                ? QuestionStatusType.SOLVED.value : QuestionStatusType.TRIED.value;
        if (st == null) {
            st = new QuestionStatus();
            st.setUserId(userId);
            st.setQuestionId(questionId);
            st.setStatus(target);
            st.setLastSubmissionId(submissionId);
            questionStatusMapper.insert(st);
        } else {
            // solved 一旦达成不回退
            if (verdict == Verdict.AC || !QuestionStatusType.SOLVED.value.equals(st.getStatus())) {
                st.setStatus(target);
            }
            st.setLastSubmissionId(submissionId);
            questionStatusMapper.update(st, new QueryWrapper<QuestionStatus>()
                    .eq("user_id", userId).eq("question_id", questionId));
        }
    }
}
