package com.codedojo.question.model.enums;

/**
 * 提交流程状态，与最终判题结果 verdict 分开。
 */
public enum SubmissionStatus {
    QUEUED("queued"),
    RUNNING("running"),
    DONE("done");

    public final String value;

    SubmissionStatus(String value) {
        this.value = value;
    }

    public static boolean isValid(String status) {
        return from(status) != null;
    }

    public static boolean isTerminal(String status) {
        SubmissionStatus submissionStatus = from(status);
        return submissionStatus != null
                && submissionStatus != QUEUED
                && submissionStatus != RUNNING;
    }

    private static SubmissionStatus from(String status) {
        if (status == null) {
            return null;
        }
        for (SubmissionStatus candidate : values()) {
            if (candidate.value.equals(status)) {
                return candidate;
            }
        }
        return null;
    }
}
