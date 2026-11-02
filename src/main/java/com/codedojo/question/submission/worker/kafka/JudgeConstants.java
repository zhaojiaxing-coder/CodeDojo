package com.codedojo.question.submission.worker.kafka;

import com.codedojo.question.model.enums.SubmissionStatus;

/**
 * 判题队列相关常量。
 */
public final class JudgeConstants {

    public static final String TOPIC_JUDGE_JOBS = "judge-jobs";
    public static final String GROUP_JUDGE_WORKERS = "judge-workers";

    /** 提交状态：排队中 */
    public static final String STATUS_QUEUED = SubmissionStatus.QUEUED.value;
    /** 提交状态：判题中 */
    public static final String STATUS_RUNNING = SubmissionStatus.RUNNING.value;
    /** 提交状态：判题完成（无论最终 verdict 是什么） */
    public static final String STATUS_DONE = SubmissionStatus.DONE.value;

    private JudgeConstants() {
    }
}
