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
}
