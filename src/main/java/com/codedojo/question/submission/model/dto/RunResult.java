package com.codedojo.question.submission.model.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class RunResult {
    /**
     * 判定结果。
     *
     * <p>取值域**不等于** {@link com.codedojo.question.model.enums.Verdict}：单输入调试模式
     * （{@link com.codedojo.question.submission.application.RunCodeService#run}）跑通时返回
     * 字符串 {@code "OK"} 而不是 {@code "AC"} ——
     * 单输入调试没有期望输出可比对，只能说明「跑通了」，语义上不是「答案正确」。
     * 前端对应类型见 {@code frontend/src/api/types.ts} 的 {@code RunVerdict}。
     */
    private String verdict;
    /** 平台侧没能完成运行时的原因；与 verdict 互斥。 */
    private String failureReason;
    /** 单输入调试模式的输出 */
    private String stdout;
    /** 编译错误 / System.err 调试输出都在这里；单输入与 official 两种模式都必须下发 */
    private String stderr;
    private long timeMs;
    /** 官方用例模式的逐用例结果 */
    private List<RunCaseResult> cases;

    public RunResult(String verdict, String stdout, String stderr, long timeMs, List<RunCaseResult> cases) {
        this(verdict, null, stdout, stderr, timeMs, cases);
    }
}
