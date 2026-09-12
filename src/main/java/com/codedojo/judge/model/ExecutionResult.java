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

    public ExecutionResult(int exitCode, boolean timedOut, String stdout, String stderr,
                           boolean outputTruncated) {
        this(exitCode, timedOut, stdout, stderr, outputTruncated, null);
    }

    public static ExecutionResult infrastructureFailure(ExecutionFailureReason reason, String detail) {
        return new ExecutionResult(-1, false, "", detail == null ? "" : detail, false, reason);
    }

    public boolean isInfrastructureFailure() {
        return failureReason != null;
    }
}
