package com.codedojo.judge.kafka;

/**
 * 判题队列相关常量。
 */
public final class JudgeConstants {

    public static final String TOPIC_JUDGE_JOBS = "judge-jobs";
    public static final String GROUP_JUDGE_WORKERS = "judge-workers";

    /** 提交状态：排队中 */
    public static final String STATUS_QUEUED = "queued";
    /** 提交状态：判题中 */
    public static final String STATUS_RUNNING = "running";

    private JudgeConstants() {
    }
}
