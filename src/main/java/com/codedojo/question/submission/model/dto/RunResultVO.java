package com.codedojo.question.submission.model.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class RunResultVO {
    /** 判定结果。 */
    private String verdict;
    /** 平台侧没能完成运行时的原因；与 verdict 互斥。 */
    private String failureReason;
    /** 单输入调试模式的输出 */
    private String stdout;
    /** 编译错误 / System.err 调试输出都在这里；单输入与 official 两种模式都必须下发 */
    private String stderr;
    private long timeMs;
    /** 官方用例模式的逐用例结果 */
    private List<RunCaseVO> cases;

    public RunResultVO(String verdict, String stdout, String stderr, long timeMs, List<RunCaseVO> cases) {
        this(verdict, null, stdout, stderr, timeMs, cases);
    }
}
