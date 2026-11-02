package com.codedojo.judge.model;

import com.codedojo.question.model.enums.FailureReason;
import com.codedojo.question.model.enums.Verdict;

/**
 * 单输入「运行」结果：不做输出比对，仅编译并跑一次，捕获 stdout/stderr。
 *
 * <p>{@code verdict} 为 AC 只表示「程序正常退出」，不是判题通过；这与判题路径一样，
 * 与平台侧原因（{@code failureReason}）互斥。
 */
public record RunReport(Verdict verdict, FailureReason failureReason, String stdout, String stderr, long timeMs) {

    public RunReport {
        if ((verdict == null) == (failureReason == null)) {
            throw new IllegalArgumentException("verdict 与 failureReason 必须恰好有一个非空：verdict="
                    + verdict + " failureReason=" + failureReason);
        }
    }

    public static RunReport ran(Verdict verdict, String stdout, String stderr, long timeMs) {
        return new RunReport(verdict, null, stdout, stderr, timeMs);
    }

    public static RunReport failure(FailureReason reason, String detail) {
        return new RunReport(null, reason, "", detail, 0);
    }

    /** 前端展示用的判定字符串：跑通是 "OK"（没有期望输出可比对），其余用枚举名。 */
    public String displayVerdict() {
        if (failureReason != null) {
            return failureReason.name();
        }
        return verdict == Verdict.AC ? "OK" : verdict.name();
    }
}
