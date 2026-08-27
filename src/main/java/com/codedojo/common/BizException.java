package com.codedojo.common;

import org.springframework.http.HttpStatus;

public class BizException extends RuntimeException {
    public final int code;
    public final HttpStatus httpStatus;

    public BizException(ErrorCode ec, String message) {
        super(message);
        this.code = ec.code;
        this.httpStatus = ec.httpStatus;
    }
}
