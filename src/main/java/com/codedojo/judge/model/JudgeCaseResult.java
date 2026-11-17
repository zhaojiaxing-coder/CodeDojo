package com.codedojo.judge.model;

import lombok.AllArgsConstructor;
import lombok.Data;

/** 一条用例的判题结果。 */
@Data
@AllArgsConstructor
public class JudgeCaseResult {
    private Long judgeCaseId;
    private Verdict verdict;
    private String actualOutput;
    private long timeMs;

    public JudgeCaseResult(Verdict verdict, String actualOutput, long timeMs) {
        this(null, verdict, actualOutput, timeMs);
    }
}
