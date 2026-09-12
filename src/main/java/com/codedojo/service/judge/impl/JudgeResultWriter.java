package com.codedojo.service.judge.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.codedojo.judge.kafka.JudgeConstants;
import com.codedojo.judge.model.JudgeReport;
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
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 判题结果落库（单一事务）：用例明细 + 提交终态 + 题目状态一次提交。
 * 缓存失效应由调用方在事务提交成功之后执行。
 * 幂等：submission_result 的唯一索引 uk_submission_case 是最终防线，
 * 写入前先检查明细是否已存在（重复消费只写一份）。
 */
@Slf4j
@Service
public class JudgeResultWriter {

    private final SubmissionResultMapper submissionResultMapper;
    private final SubmissionMapper submissionMapper;
    private final QuestionStatusMapper questionStatusMapper;

    public JudgeResultWriter(SubmissionResultMapper submissionResultMapper,
                             SubmissionMapper submissionMapper,
                             QuestionStatusMapper questionStatusMapper) {
        this.submissionResultMapper = submissionResultMapper;
        this.submissionMapper = submissionMapper;
        this.questionStatusMapper = questionStatusMapper;
    }

    @Transactional
    public void persist(Submission s, JudgeReport report, List<JudgeCase> cases) {
        persist(s, report, cases, null);
    }

    @Transactional
    public void persist(Submission s, JudgeReport report, List<JudgeCase> cases, String workerToken) {
        Long existing = submissionResultMapper.selectCount(
                new QueryWrapper<SubmissionResult>().eq("submission_id", s.getId()));
        if (existing != null && existing > 0) {
            log.warn("submission results already exist, skip: {}", s.getId());
            s.setStatus(JudgeConstants.STATUS_DONE);
            completeSubmission(s, workerToken);
            return;
        }

        List<CaseResult> caseResults = report.cases();
        Map<Long, JudgeCase> caseById = cases.stream()
                .collect(Collectors.toMap(JudgeCase::getId, Function.identity()));
        int passed = 0;
        for (CaseResult cr : caseResults) {
            Long caseId = cr.getJudgeCaseId();
            if (caseId == null || !caseById.containsKey(caseId)) {
                // 宁可炸掉也不能猜：按下标对齐会在用例被并发增删时把结果挂到别的用例上，
                // 而且错位之后没有任何迹象可查。
                throw new IllegalStateException("判题结果缺少可用的用例身份：submission=" + s.getId()
                        + " caseId=" + caseId + "（结果必须按 judgeCaseId 与用例对齐）");
            }
            SubmissionResult sr = new SubmissionResult();
            sr.setSubmissionId(s.getId());
            sr.setJudgeCaseId(caseId);
            sr.setVerdict(cr.getVerdict().name());
            sr.setActualOutput(cr.getActualOutput());
            sr.setTimeMs(cr.getTimeMs());
            try {
                submissionResultMapper.insert(sr);
            } catch (DuplicateKeyException e) {
                // 唯一索引兜底：并发下另一消费者已写入同一明细，放弃本次写入
                log.warn("duplicate submission_result ignored: submission={} case={}", s.getId(), caseId);
                s.setStatus(JudgeConstants.STATUS_DONE);
                s.setVerdict(report.verdict() == null ? null : report.verdict().name());
                s.setFailureReason(report.failureReason() == null ? null : report.failureReason().name());
                completeSubmission(s, workerToken);
                return;
            }
            if (cr.getVerdict() == Verdict.AC) {
                passed++;
            }
        }

        long maxMs = caseResults.stream().mapToLong(CaseResult::getTimeMs).max().orElse(0);
        s.setStatus(JudgeConstants.STATUS_DONE);
        s.setVerdict(report.verdict() == null ? null : report.verdict().name());
        s.setFailureReason(report.failureReason() == null ? null : report.failureReason().name());
        s.setTimeMs(maxMs);
        s.setCompileError(report.compileError());
        s.setPassedCount(passed);
        s.setTotalCount(cases.size());
        completeSubmission(s, workerToken);
        if (report.verdict() != null) {
            // 只有「用户代码跑了」才谈得上做题状态；平台侧没跑成不该把题标成 tried
            updateQuestionStatus(s.getUserId(), s.getQuestionId(), s.getId(), report.verdict());
        }
    }

    private void completeSubmission(Submission s, String workerToken) {
        if (workerToken == null) {
            submissionMapper.updateById(s);
            return;
        }
        int updated = submissionMapper.update(null, new UpdateWrapper<Submission>()
                .eq("id", s.getId())
                .eq("status", JudgeConstants.STATUS_RUNNING)
                .eq("worker_token", workerToken)
                .set("status", s.getStatus())
                .set("verdict", s.getVerdict())
                .set("failure_reason", s.getFailureReason())
                .set("time_ms", s.getTimeMs())
                .set("compile_error", s.getCompileError())
                .set("passed_count", s.getPassedCount())
                .set("total_count", s.getTotalCount())
                .set("worker_token", null)
                .set("lease_until", null));
        if (updated != 1) {
            throw new IllegalStateException("判题租约已丢失：submission=" + s.getId());
        }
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
