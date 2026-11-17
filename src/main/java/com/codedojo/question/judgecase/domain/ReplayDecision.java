package com.codedojo.question.judgecase.domain;

/** 「该不该算转换通过」的纯判定：把这件事从「怎么跑代码」里拆出来。 */
public record ReplayDecision(boolean converted, String convertStatus, String reason) {

    public static final String CONVERT_OK = "ok";

    /** 转换失败的持久化取值。 */
    public static final String CONVERT_BROKEN = "待修复";

    public static ReplayDecision noOfficialCases() {
        return new ReplayDecision(false, null,
                "该题没有官方用例，回放无法进行；转换状态保持不变");
    }

    /** 没有可用作判定的参考解（一条都没有，或够不上共识所需的条数）。 */
    public static ReplayDecision noUsableOracle(int anchoredCount) {
        return new ReplayDecision(false, null,
                "可用参考解 " + anchoredCount + " 条（共识判定需要至少 2 条能通过全部官方用例的参考解）；"
                        + "转换状态保持不变");
    }

    /** 参考解全部通过该题的官方用例 → 转换可用。 */
    public static ReplayDecision oraclePassed(int anchoredCount) {
        return new ReplayDecision(true, CONVERT_OK,
                anchoredCount + " 条参考解全部通过该题全部官方用例");
    }
}
