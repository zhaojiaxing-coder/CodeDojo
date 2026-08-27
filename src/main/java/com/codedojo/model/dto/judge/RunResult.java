package com.codedojo.model.dto.judge;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class RunResult {
    /** OK / AC / WA / CE / TLE / RE / MLE / SYSTEM_ERROR */
    private String verdict;
    /** 单输入调试模式的输出 */
    private String stdout;
    private String stderr;
    private long timeMs;
    /** 官方用例模式的逐用例结果 */
    private List<RunCaseResult> cases;
}
