package com.codedojo.question.submission.worker;

/** 提交判题任务的统一入口；local 与 deploy 只替换派发实现。 */
public interface JudgeTaskDispatcher {
    void dispatch(Long submissionId);
}
