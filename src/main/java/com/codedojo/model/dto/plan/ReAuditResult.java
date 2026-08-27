package com.codedojo.model.dto.plan;

import lombok.AllArgsConstructor;
import lombok.Data;

@Data
@AllArgsConstructor
public class ReAuditResult {
    private boolean convertOk;
    private String convertStatus;
    private int consensusCount;
    private int suspectCount;
}
