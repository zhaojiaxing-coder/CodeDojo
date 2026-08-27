package com.codedojo.judge.executor;

import com.codedojo.judge.model.ExecutionRequest;
import com.codedojo.judge.model.ExecutionResult;

public interface JudgeExecutor {
    ExecutionResult execute(ExecutionRequest request);
}
