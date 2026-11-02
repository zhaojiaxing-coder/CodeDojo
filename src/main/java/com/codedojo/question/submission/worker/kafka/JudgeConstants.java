package com.codedojo.question.submission.worker.kafka;

/**
 * 判题队列相关常量。
 */
public final class JudgeConstants {

    public static final String TOPIC_JUDGE_JOBS = "judge-jobs";
    public static final String GROUP_JUDGE_WORKERS = "judge-workers";

    private JudgeConstants() {
    }
}
