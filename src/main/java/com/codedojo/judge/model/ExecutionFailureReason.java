package com.codedojo.judge.model;

/** 进程执行基础设施错误，不属于用户代码的运行结果。 */
public enum ExecutionFailureReason {
    PROCESS_START_FAILED,
    PROCESS_IO_FAILED,
    PROCESS_WAIT_FAILED
}
