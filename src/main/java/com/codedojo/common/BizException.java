package com.codedojo.common;

import org.springframework.http.HttpStatus;

public class BizException extends RuntimeException {
    public final int code;
    public final HttpStatus httpStatus;

    public BizException(ErrorCode errorCode) {
        this(errorCode, errorCode.message);
    }

    public BizException(ErrorCode errorCode, String message) {
        super(message);
        this.code = errorCode.code;
        this.httpStatus = errorCode.httpStatus;
    }
}
