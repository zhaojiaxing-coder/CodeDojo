package com.codedojo.question.model.enums;

/**
 * 平台侧没能产出判题结果的原因。
 *
 * <p>与 {@link Verdict} 互斥：一条提交要么有用户代码的结果，要么有平台侧原因，不会两者都有。
 */
public enum FailureReason {
    /** 题目没有任何可信用例（official / consensus / approved）。 */
    NO_TEST_CASE,
    /** 题目转换（ACM 模板/格式）未通过校验，禁止判题。 */
    CONVERT_BROKEN,
    /** 判题过程本身出错（进程异常、工作目录不可写等）。 */
    SYSTEM_ERROR
}
