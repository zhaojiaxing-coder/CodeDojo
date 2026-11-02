package com.codedojo.question.judgecase.domain;

/**
 * 「该不该算转换通过」的纯判定：把这件事从「怎么跑代码」里拆出来。
 *
 * <p><b>判定依据只有参考解，起步模板不参与。</b>改造前这里拿 {@code question.main_template}
 * 当 oracle，而起步模板的真实内容是给编辑器用的空骨架（打印一行占位），于是「模板跑不过官方
 * 用例」几乎恒真 → convert_status 被写成「待修复」。而 Java 侧没有任何编辑题目的端点，
 * 判题又会拒绝非 ok 的题目，所以一次真 apply 就把题永久锁死。起步模板的职责是编辑器初值，
 * 不是正确性证明。
 *
 * <p>{@code convertStatus} 为 {@code null} 表示「不要写这一列」——两种情况下用它：
 * 题目没有官方用例，或者没有足够的参考解可以形成判定。这两种都是「没有证据」，
 * 既不能判通过，也没有理由把它翻成失败。宁可少不能多。
 */
public record ReplayDecision(boolean converted, String convertStatus, String reason) {

    public static final String CONVERT_OK = "ok";

    /**
     * 转换失败的持久化取值。历史数据与导入管线都写这个中文串，改成英文枚举需要一次迁移。
     * 注意：re-audit **不再写**这个值——判定只认参考解，而「参考解存在但都跑不过官方用例」
     * 这种情况缺少可用的处置手段（没有编辑题目的端点），写了就锁题。保留常量只为识别存量数据。
     */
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
