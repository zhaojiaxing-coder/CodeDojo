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
    /** 判题工作目录的总占用超过上限，进程被看门狗终止。 */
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
