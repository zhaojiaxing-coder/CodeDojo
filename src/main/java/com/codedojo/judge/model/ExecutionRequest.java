package com.codedojo.judge.model;

import lombok.AllArgsConstructor;
import lombok.Data;

@Data
@AllArgsConstructor
public class ExecutionRequest {
    private String workDir;
    private String[] command;
    private String stdin;
    private long timeoutMs;
    private long maxOutputBytes;
}
