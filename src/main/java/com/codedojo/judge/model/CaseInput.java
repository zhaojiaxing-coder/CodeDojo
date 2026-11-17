package com.codedojo.judge.model;

import lombok.AllArgsConstructor;
import lombok.Data;

/** 一次判题要用到的一条用例输入。 */
@Data
@AllArgsConstructor
public class CaseInput {
    private Long judgeCaseId;
    private String input;
    private String expected;

    public CaseInput(String input, String expected) {
        this(null, input, expected);
    }
}
