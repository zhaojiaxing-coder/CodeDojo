package com.codedojo.question.submission.application;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.codedojo.common.BizException;
import com.codedojo.common.ErrorCode;
import com.codedojo.question.mapper.SubmissionMapper;
import com.codedojo.question.mapper.SubmissionResultMapper;
import com.codedojo.question.model.enums.SubmissionStatus;
import com.codedojo.question.submission.lifecycle.SubmissionLifecycle;
import com.codedojo.question.submission.model.entity.Submission;
import com.codedojo.question.submission.model.entity.SubmissionResult;
import com.codedojo.question.submission.worker.JudgeTaskDispatcher;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** 管理员重判：把一条已完成的提交退回队列。 */
@Slf4j
@Service
public class RejudgeService {

    private final SubmissionMapper submissionMapper;
    private final SubmissionResultMapper resultMapper;
    private final SubmissionLifecycle lifecycle;
    private final JudgeTaskDispatcher dispatcher;

    public RejudgeService(SubmissionMapper submissionMapper,
                          SubmissionResultMapper resultMapper,
                          SubmissionLifecycle lifecycle,
                          JudgeTaskDispatcher dispatcher) {
        this.submissionMapper = submissionMapper;
        this.resultMapper = resultMapper;
        this.lifecycle = lifecycle;
        this.dispatcher = dispatcher;
    }

    @Transactional
    public void rejudge(Long submissionId) {
        Submission submission = submissionMapper.selectById(submissionId);
        if (submission == null) {
            throw new BizException(ErrorCode.SUBMISSION_NOT_FOUND);
        }
        if (!SubmissionStatus.DONE.value.equals(submission.getStatus())) {
            throw new BizException(ErrorCode.SUBMISSION_NOT_REJUDGEABLE);
        }
        if (!lifecycle.requeueForRejudge(submissionId)) {
            // 读与条件更新之间被别的请求改过状态
            throw new BizException(ErrorCode.SUBMISSION_NOT_REJUDGEABLE);
        }
        resultMapper.delete(new LambdaQueryWrapper<SubmissionResult>()
                .eq(SubmissionResult::getSubmissionId, submissionId));

        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                try {
                    dispatcher.dispatch(submissionId);
                } catch (RuntimeException e) {
                    // 已提交，不能再回滚；留在 queued，由过期回收任务重新投递
                    log.warn("重新判题投递失败 submissionId={}", submissionId, e);
                }
            }
        });
    }
}
