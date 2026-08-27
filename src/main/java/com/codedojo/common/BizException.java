package com.codedojo.common;

public class BizException extends RuntimeException {
    public final int code;

    public BizException(ErrorCode ec, String message) {
        super(message);
        this.code = ec.code;
    }
}
