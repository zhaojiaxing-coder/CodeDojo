package com.codedojo.service.judge.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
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
        Long existing = submissionResultMapper.selectCount(
                new QueryWrapper<SubmissionResult>().eq("submission_id", s.getId()));
        if (existing != null && existing > 0) {
            log.warn("submission results already exist, skip: {}", s.getId());
            s.setStatus(JudgeConstants.STATUS_DONE);
            submissionMapper.updateById(s);
            return;
        }

        List<CaseResult> caseResults = report.getCases();
        int passed = 0;
        for (int i = 0; i < caseResults.size() && i < cases.size(); i++) {
            CaseResult cr = caseResults.get(i);
            SubmissionResult sr = new SubmissionResult();
            sr.setSubmissionId(s.getId());
            sr.setJudgeCaseId(cases.get(i).getId());
            sr.setVerdict(cr.getVerdict().name());
            sr.setActualOutput(cr.getActualOutput());
            sr.setTimeMs(cr.getTimeMs());
            try {
                submissionResultMapper.insert(sr);
            } catch (DuplicateKeyException e) {
                // 唯一索引兜底：并发下另一消费者已写入同一明细，放弃本次写入
                log.warn("duplicate submission_result ignored: submission={} case={}",
                        s.getId(), cases.get(i).getId());
                s.setStatus(JudgeConstants.STATUS_DONE);
                s.setVerdict(report.getVerdict().name());
                submissionMapper.updateById(s);
                return;
            }
            if (cr.getVerdict() == Verdict.AC) {
                passed++;
            }
        }

        long maxMs = caseResults.stream().mapToLong(CaseResult::getTimeMs).max().orElse(0);
        s.setStatus(JudgeConstants.STATUS_DONE);
        s.setVerdict(report.getVerdict().name());
        s.setTimeMs(maxMs);
        s.setCompileError(report.getCompileError());
        s.setPassedCount(passed);
        s.setTotalCount(cases.size());
        submissionMapper.updateById(s);
        updateQuestionStatus(s.getUserId(), s.getQuestionId(), s.getId(), report.getVerdict());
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
