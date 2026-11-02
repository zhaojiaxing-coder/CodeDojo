package com.codedojo.question.submission.model.dto;

import com.codedojo.question.model.enums.Verdict;
import lombok.AllArgsConstructor;
import lombok.Data;

/**
 * 一条用例的判题结果。
 *
 * <p>{@code judgeCaseId} 是这条结果所属用例的身份，落库时按它对齐；为 {@code null} 表示
 * 这次判题没有用例身份（例如共识自省里跑参考解），此时不允许直接落库。
 */
@Data
@AllArgsConstructor
public class CaseResult {
    private Long judgeCaseId;
    private Verdict verdict;
    private String actualOutput;
    private long timeMs;

    public CaseResult(Verdict verdict, String actualOutput, long timeMs) {
        this(null, verdict, actualOutput, timeMs);
    }
}
