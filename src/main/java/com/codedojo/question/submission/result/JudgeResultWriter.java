package com.codedojo.question.submission.result;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.codedojo.question.submission.worker.kafka.JudgeConstants;
import com.codedojo.judge.model.JudgeReport;
import com.codedojo.question.persistence.QuestionStatusMapper;
import com.codedojo.question.persistence.SubmissionMapper;
import com.codedojo.question.persistence.SubmissionResultMapper;
import com.codedojo.question.submission.model.dto.CaseResult;
import com.codedojo.question.submission.model.entity.Submission;
import com.codedojo.question.submission.model.entity.SubmissionResult;
import com.codedojo.question.model.entity.JudgeCase;
import com.codedojo.question.model.entity.QuestionStatus;
import com.codedojo.question.model.enums.QuestionStatusType;
import com.codedojo.question.model.enums.Verdict;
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
    public void persist(Submission submission, JudgeReport report, List<JudgeCase> cases) {
        persist(submission, report, cases, null);
    }

    @Transactional
    public void persist(Submission submission, JudgeReport report, List<JudgeCase> cases, String workerToken) {
        Long existing = submissionResultMapper.selectCount(
                new QueryWrapper<SubmissionResult>().eq("submission_id", submission.getId()));
        if (existing != null && existing > 0) {
            log.warn("submission results already exist, skip: {}", submission.getId());
            submission.setStatus(JudgeConstants.STATUS_DONE);
            completeSubmission(submission, workerToken);
            return;
        }

        List<CaseResult> caseResults = report.cases();
        Map<Long, JudgeCase> caseById = cases.stream()
                .collect(Collectors.toMap(JudgeCase::getId, Function.identity()));
        int passed = 0;
        for (CaseResult caseResult : caseResults) {
            Long caseId = caseResult.getJudgeCaseId();
            if (caseId == null || !caseById.containsKey(caseId)) {
                // 宁可炸掉也不能猜：按下标对齐会在用例被并发增删时把结果挂到别的用例上，
                // 而且错位之后没有任何迹象可查。
                throw new IllegalStateException("判题结果缺少可用的用例身份：submission=" + submission.getId()
                        + " caseId=" + caseId + "（结果必须按 judgeCaseId 与用例对齐）");
            }
            SubmissionResult submissionResult = new SubmissionResult();
            submissionResult.setSubmissionId(submission.getId());
            submissionResult.setJudgeCaseId(caseId);
            submissionResult.setVerdict(caseResult.getVerdict().name());
            submissionResult.setActualOutput(caseResult.getActualOutput());
            submissionResult.setTimeMs(caseResult.getTimeMs());
            try {
                submissionResultMapper.insert(submissionResult);
            } catch (DuplicateKeyException e) {
                // 唯一索引兜底：并发下另一消费者已写入同一明细，放弃本次写入
                log.warn("duplicate submission_result ignored: submission={} case={}", submission.getId(), caseId);
                submission.setStatus(JudgeConstants.STATUS_DONE);
                submission.setVerdict(report.verdict() == null ? null : report.verdict().name());
                submission.setFailureReason(report.failureReason() == null ? null : report.failureReason().name());
                completeSubmission(submission, workerToken);
                return;
            }
            if (caseResult.getVerdict() == Verdict.AC) {
                passed++;
            }
        }

        long maxMs = caseResults.stream().mapToLong(CaseResult::getTimeMs).max().orElse(0);
        submission.setStatus(JudgeConstants.STATUS_DONE);
        submission.setVerdict(report.verdict() == null ? null : report.verdict().name());
        submission.setFailureReason(report.failureReason() == null ? null : report.failureReason().name());
        submission.setTimeMs(maxMs);
        submission.setCompileError(report.compileError());
        submission.setPassedCount(passed);
        submission.setTotalCount(cases.size());
        completeSubmission(submission, workerToken);
        if (report.verdict() != null) {
            // 只有「用户代码跑了」才谈得上做题状态；平台侧没跑成不该把题标成 tried
            updateQuestionStatus(submission.getUserId(), submission.getQuestionId(), submission.getId(), report.verdict());
        }
    }

    private void completeSubmission(Submission submission, String workerToken) {
        if (workerToken == null) {
            submissionMapper.updateById(submission);
            return;
        }
        int updated = submissionMapper.update(null, new UpdateWrapper<Submission>()
                .eq("id", submission.getId())
                .eq("status", JudgeConstants.STATUS_RUNNING)
                .eq("worker_token", workerToken)
                .set("status", submission.getStatus())
                .set("verdict", submission.getVerdict())
                .set("failure_reason", submission.getFailureReason())
                .set("time_ms", submission.getTimeMs())
                .set("compile_error", submission.getCompileError())
                .set("passed_count", submission.getPassedCount())
                .set("total_count", submission.getTotalCount())
                .set("worker_token", null)
                .set("lease_until", null));
        if (updated != 1) {
            throw new IllegalStateException("判题租约已丢失：submission=" + submission.getId());
        }
    }

    private void updateQuestionStatus(Long userId, Long questionId, Long submissionId, Verdict verdict) {
        if (userId == null) {
            return;
        }
        boolean hasRow = questionStatusMapper.selectOne(new QueryWrapper<QuestionStatus>()
                .eq("user_id", userId).eq("question_id", questionId)) != null;
        if (!hasRow) {
            QuestionStatus fresh = new QuestionStatus();
            fresh.setUserId(userId);
            fresh.setQuestionId(questionId);
            fresh.setStatus(verdict == Verdict.AC
                    ? QuestionStatusType.SOLVED.value : QuestionStatusType.TRIED.value);
            fresh.setLastSubmissionId(submissionId);
            try {
                questionStatusMapper.insert(fresh);
                return;
            } catch (DuplicateKeyException e) {
                // 并发首提同一道题：两条判题线程都读到「没有状态行」，输的那条撞主键
                // (user_id, question_id)。**绝不能让它抛出去**——它和刚写好的判题结果在同一个
                // 事务里，抛出去会把明细与终态一起回滚，任务随后重投，用户代码白跑（重试上限 3 次）。
                // 也不能在这里再 selectOne：本事务的快照在更早的读取时就定了，看不到并发赢家
                // 刚提交的那行，读回来仍是 null。所以退化成下面这个不看行的守卫式 UPDATE。
                log.warn("question_status 并发首提，插入竞争失败，退回 UPDATE：user={} question={}",
                        userId, questionId);
            }
        }
        applyStatus(userId, questionId, submissionId, verdict);
    }

    /**
     * 不看当前行的写入：{@code solved} 一旦达成不回退。
     *
     * <p>规则放在 SQL 条件里而不是「先读一遍再决定」——并发下读到的那份快照可能已经过期，
     * 用它做判断会把刚拿到的 solved 打回 tried。
     */
    private void applyStatus(Long userId, Long questionId, Long submissionId, Verdict verdict) {
        if (verdict == Verdict.AC) {
            questionStatusMapper.update(null, new UpdateWrapper<QuestionStatus>()
                    .eq("user_id", userId).eq("question_id", questionId)
                    .set("status", QuestionStatusType.SOLVED.value)
                    .set("last_submission_id", submissionId));
            return;
        }
        int changed = questionStatusMapper.update(null, new UpdateWrapper<QuestionStatus>()
                .eq("user_id", userId).eq("question_id", questionId)
                .ne("status", QuestionStatusType.SOLVED.value)
                .set("status", QuestionStatusType.TRIED.value)
                .set("last_submission_id", submissionId));
        if (changed == 0) {
            // 已经是 solved（条件落空）：状态不回退，但最近一次提交仍要推进
            questionStatusMapper.update(null, new UpdateWrapper<QuestionStatus>()
                    .eq("user_id", userId).eq("question_id", questionId)
                    .set("last_submission_id", submissionId));
        }
    }
}
