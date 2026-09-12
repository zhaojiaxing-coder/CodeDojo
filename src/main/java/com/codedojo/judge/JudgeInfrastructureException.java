package com.codedojo.judge;

/** 判题基础设施暂时不可用；调用方应保留任务并触发重试。 */
public class JudgeInfrastructureException extends RuntimeException {
    public JudgeInfrastructureException(String message) {
        super(message);
    }

    public JudgeInfrastructureException(String message, Throwable cause) {
        super(message, cause);
    }
}
