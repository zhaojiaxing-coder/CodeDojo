package com.codedojo.judge.model;

import com.codedojo.model.dto.judge.CaseResult;
import com.codedojo.model.enums.Verdict;
import lombok.AllArgsConstructor;
import lombok.Data;

import java.util.List;

@Data
@AllArgsConstructor
public class JudgeReport {
    private Verdict verdict;
    private List<CaseResult> cases;
    private String compileError;
}
