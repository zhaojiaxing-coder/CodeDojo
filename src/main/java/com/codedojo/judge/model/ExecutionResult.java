package com.codedojo.judge.model;

import lombok.AllArgsConstructor;
import lombok.Data;

@Data
@AllArgsConstructor
public class ExecutionResult {
    private int exitCode;
    private boolean timedOut;
    private String stdout;
    private String stderr;
    private boolean outputTruncated;
    private ExecutionFailureReason failureReason;
    /**
     * 判题工作目录的总占用超过上限，进程被看门狗终止。
     *
     * <p>刻意不是 {@link ExecutionFailureReason}：那里的每一项都意味着「平台没跑成、要重投」，
     * 而写爆磁盘的是用户代码，判题平台本身没坏。混进去会让一次资源滥用变成整轮重投。
     */
    private boolean diskLimitExceeded;

    public ExecutionResult(int exitCode, boolean timedOut, String stdout, String stderr,
                           boolean outputTruncated) {
        this(exitCode, timedOut, stdout, stderr, outputTruncated, null, false);
    }

    public ExecutionResult(int exitCode, boolean timedOut, String stdout, String stderr,
                           boolean outputTruncated, ExecutionFailureReason failureReason) {
        this(exitCode, timedOut, stdout, stderr, outputTruncated, failureReason, false);
    }

    public static ExecutionResult infrastructureFailure(ExecutionFailureReason reason, String detail) {
        return new ExecutionResult(-1, false, "", detail == null ? "" : detail, false, reason);
    }

    public boolean isInfrastructureFailure() {
        return failureReason != null;
    }
}
