package com.codedojo.model.enums;

public enum Verdict {
    AC, WA, TLE, CE, RE, MLE, SYSTEM_ERROR,
    /** 题目没有任何可信用例（official/consensus/approved），禁止判为 AC。 */
    NO_TEST_CASE,
    /** 题目转换（ACM 模板/格式）未通过回放校验，禁止判题。 */
    CONVERT_BROKEN
}
