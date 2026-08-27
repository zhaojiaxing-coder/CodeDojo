package com.codedojo.judge.model;

import lombok.AllArgsConstructor;
import lombok.Data;

@Data
@AllArgsConstructor
public class CaseInput {
    private String input;
    private String expected;
}
