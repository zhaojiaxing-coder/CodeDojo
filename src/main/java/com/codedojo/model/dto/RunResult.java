package com.codedojo.model.dto;

import lombok.AllArgsConstructor;
import lombok.Data;

@Data
@AllArgsConstructor
public class RunResult {
    /** OK / CE / TLE / RE / MLE / SYSTEM_ERROR */
    private String verdict;
    private String stdout;
    private String stderr;
    private long timeMs;
}
