package com.codedojo.judge.model;

import com.codedojo.question.submission.model.dto.CaseResult;
import com.codedojo.question.model.enums.FailureReason;
import com.codedojo.question.model.enums.Verdict;

import java.util.List;

/**
 * 一次判题的报告。
 *
 * <p>不变量：{@code verdict} 与 {@code failureReason} **恰好有一个非空**。
 * 前者是用户代码的结果，后者是平台侧没能产出结果的原因；改造前它们共用一个枚举，
 * 于是「你的代码没过」和「平台没准备好」在库里、接口上、界面上都分不开。
 *
 * @param verdict       用户代码的结果（平台侧失败时为 null）
 * @param failureReason 平台侧原因（正常判题时为 null）
 * @param cases         逐用例结果，按用例身份对齐；没跑到的用例不会出现在这里
 * @param message       编译错误文本（CE）或平台侧失败详情
 */
public record JudgeReport(Verdict verdict,
                          FailureReason failureReason,
                          List<CaseResult> cases,
                          String message) {

    public JudgeReport {
        if ((verdict == null) == (failureReason == null)) {
            throw new IllegalArgumentException("verdict 与 failureReason 必须恰好有一个非空：verdict="
                    + verdict + " failureReason=" + failureReason);
        }
        cases = List.copyOf(cases);
    }

    /** 用户代码跑完了（无论过没过）。 */
    public static JudgeReport graded(Verdict verdict, List<CaseResult> cases, String message) {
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
