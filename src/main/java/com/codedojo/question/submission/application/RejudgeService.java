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
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * 管理员重判：把一条已完成的提交退回队列。
 *
 * <p>先清旧明细再退回队列，两步在同一事务里；投递放在 afterCommit，
 * 避免 worker 在事务提交前认领到旧的运行状态。</p>
 */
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
                dispatcher.dispatch(submissionId);
            }
        });
    }
}
