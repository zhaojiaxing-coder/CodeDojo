package com.codedojo.common;

public enum ErrorCode {
    QUESTION_NOT_FOUND(40401),
    SYSTEM_ERROR(50000);

    public final int code;

    ErrorCode(int code) {
        this.code = code;
    }
}
