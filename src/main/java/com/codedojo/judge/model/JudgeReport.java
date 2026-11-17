package com.codedojo.judge.model;


import java.util.List;

/** 一次判题的报告。 */
public record JudgeReport(Verdict verdict,
                          FailureReason failureReason,
                          List<JudgeCaseResult> cases,
                          String message) {

    public JudgeReport {
        if ((verdict == null) == (failureReason == null)) {
            throw new IllegalArgumentException("verdict 与 failureReason 必须恰好有一个非空：verdict="
                    + verdict + " failureReason=" + failureReason);
        }
        cases = List.copyOf(cases);
    }

    /** 用户代码跑完了（无论过没过）。 */
    public static JudgeReport graded(Verdict verdict, List<JudgeCaseResult> cases, String message) {
        return new JudgeReport(verdict, null, cases, message);
    }

    /** 平台侧没能产出结果。 */
    public static JudgeReport failure(FailureReason reason, String detail) {
        return new JudgeReport(null, reason, List.of(), detail);
    }

    public boolean isFailure() {
        return failureReason != null;
    }

    /** 编译错误文本；仅在 CE 时有意义。 */
    public String compileError() {
        return verdict == Verdict.CE ? message : null;
    }

    /** 指标用的标签：结果名，或平台侧原因名。 */
    public String outcomeLabel() {
        return verdict != null ? verdict.name() : failureReason.name();
    }
}
