package com.codedojo.judge.model;

import com.codedojo.model.enums.Verdict;
import lombok.AllArgsConstructor;
import lombok.Data;

/**
 * 单输入「运行」结果：不做输出比对，仅编译并跑一次，捕获 stdout/stderr。
 * verdict 为 AC 表示程序正常退出（非判题通过）。
 */
@Data
@AllArgsConstructor
public class RunReport {
    private Verdict verdict;
    private String stdout;
    private String stderr;
    private long timeMs;
}
