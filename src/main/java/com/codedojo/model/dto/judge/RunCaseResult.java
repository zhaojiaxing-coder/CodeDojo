package com.codedojo.model.dto.judge;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class RunCaseResult {
    private String input;
    private String expected;
    private String actualOutput;
    private String verdict;
}
