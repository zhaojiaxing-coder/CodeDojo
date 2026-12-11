package com.codedojo.common;

import org.springframework.http.HttpStatus;

public enum ErrorCode {
    NOT_FOUND(40400, HttpStatus.NOT_FOUND, "资源不存在"),
    QUESTION_NOT_FOUND(40401, HttpStatus.NOT_FOUND, "题目不存在"),
    USER_NOT_FOUND(40402, HttpStatus.NOT_FOUND, "用户不存在"),
    USERNAME_EXISTS(40901, HttpStatus.CONFLICT, "用户名已存在"),
    WRONG_PASSWORD(40101, HttpStatus.UNAUTHORIZED, "用户名或密码错误"),
    UNAUTHORIZED(40100, HttpStatus.UNAUTHORIZED, "未登录或登录已过期"),
    FORBIDDEN(40300, HttpStatus.FORBIDDEN, "无权访问"),
    /** 题解未解锁：还没通过这道题。 */
    SOLUTION_LOCKED(40301, HttpStatus.FORBIDDEN, "先通过这道题才能查看题解"),
    SUBMISSION_NOT_FOUND(40403, HttpStatus.NOT_FOUND, "提交记录不存在"),
    SUBMISSION_NOT_REJUDGEABLE(40902, HttpStatus.CONFLICT, "只有已完成的提交可以重新判题"),
    SOLUTION_EXISTS(40903, HttpStatus.CONFLICT, "这道题你已经写过题解"),
    /** 重审预演被阻塞（参考解不足等）：非 dry-run 会写入不可恢复的状态，必须拒绝。 */
    RE_AUDIT_BLOCKED(40904, HttpStatus.CONFLICT, "重审前置校验未通过"),
    TAG_NOT_FOUND(40404, HttpStatus.NOT_FOUND, "标签不存在"),
    JUDGE_CASE_NOT_FOUND(40405, HttpStatus.NOT_FOUND, "用例不存在"),
    REFERENCE_NOT_FOUND(40406, HttpStatus.NOT_FOUND, "参考解不存在"),
    QUESTION_COLLECTION_NOT_FOUND(40407, HttpStatus.NOT_FOUND, "题单不存在"),
    SOLUTION_NOT_FOUND(40408, HttpStatus.NOT_FOUND, "题解不存在"),
    INVALID_PARAM(40000, HttpStatus.BAD_REQUEST, "参数不合法"),
    /** 题目不可判题：转换未通过校验，或暂无任何可信用例。 */
    QUESTION_NOT_READY(40002, HttpStatus.BAD_REQUEST, "题目暂不可判题"),
    /** 不支持的语言。 */
    INVALID_LANGUAGE(40003, HttpStatus.BAD_REQUEST, "不支持的语言"),
    RATE_LIMITED(42901, HttpStatus.TOO_MANY_REQUESTS, "请求过于频繁，请稍后再试"),
    SYSTEM_ERROR(50000, HttpStatus.INTERNAL_SERVER_ERROR, "服务器内部错误，请稍后重试");

    public final int code;
    public final HttpStatus httpStatus;
    public final String message;

    ErrorCode(int code, HttpStatus httpStatus, String message) {
        this.code = code;
        this.httpStatus = httpStatus;
        this.message = message;
    }
}
