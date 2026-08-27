package com.codedojo.model.dto.judge;

import com.codedojo.model.enums.Verdict;
import lombok.AllArgsConstructor;
import lombok.Data;

@Data
@AllArgsConstructor
public class CaseResult {
    private Verdict verdict;
    private String actualOutput;
    private long timeMs;
}
