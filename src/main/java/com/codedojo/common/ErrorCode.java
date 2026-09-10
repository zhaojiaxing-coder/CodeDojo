package com.codedojo.common;

import org.springframework.http.HttpStatus;

public enum ErrorCode {
    NOT_FOUND(40400, HttpStatus.NOT_FOUND),
    QUESTION_NOT_FOUND(40401, HttpStatus.NOT_FOUND),
    USER_NOT_FOUND(40402, HttpStatus.NOT_FOUND),
    USERNAME_EXISTS(40901, HttpStatus.CONFLICT),
    WRONG_PASSWORD(40101, HttpStatus.UNAUTHORIZED),
    UNAUTHORIZED(40100, HttpStatus.UNAUTHORIZED),
    FORBIDDEN(40300, HttpStatus.FORBIDDEN),
    SUBMISSION_NOT_FOUND(40403, HttpStatus.NOT_FOUND),
    TAG_NOT_FOUND(40404, HttpStatus.NOT_FOUND),
    JUDGE_CASE_NOT_FOUND(40405, HttpStatus.NOT_FOUND),
    REFERENCE_NOT_FOUND(40406, HttpStatus.NOT_FOUND),
    LIST_NOT_FOUND(40407, HttpStatus.NOT_FOUND),
    INVALID_PARAM(40000, HttpStatus.BAD_REQUEST),
    /** 题目不可判题：转换未通过校验，或暂无任何可信用例。 */
    QUESTION_NOT_READY(40002, HttpStatus.BAD_REQUEST),
    /** 不支持的语言。 */
    INVALID_LANGUAGE(40003, HttpStatus.BAD_REQUEST),
    RATE_LIMITED(42901, HttpStatus.TOO_MANY_REQUESTS),
    SYSTEM_ERROR(50000, HttpStatus.INTERNAL_SERVER_ERROR);

    public final int code;
    public final HttpStatus httpStatus;

    ErrorCode(int code, HttpStatus httpStatus) {
        this.code = code;
        this.httpStatus = httpStatus;
    }
}
