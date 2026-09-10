package com.codedojo.judgecase;

import com.codedojo.model.enums.Verdict;

/**
 * 「回放校验」的纯判定：把「该不该算转换通过」从「怎么跑代码」里拆出来。
 *
 * <p>输入只有三件事实：题目有没有官方用例、起步模板在不在、模板跑官方用例的结果。
 * 判定本身不碰数据库、不启动进程，因此可以表驱动地测试。
 *
 * <p>{@code convertStatus} 为 {@code null} 表示「不要写这一列」——用于「没有官方用例」
 * 这种情况：既不能判定通过，也没有理由把它翻成失败（把它写成 ok 会让用户拿一个
 * 从未被验证过的题目去提交，写成失败则会在补上官方用例之前永久锁死该题）。
 */
public record ReplayDecision(boolean converted, String convertStatus, String reason) {

    public static final String CONVERT_OK = "ok";

    /**
     * 转换失败的持久化取值。历史数据与导入管线都写这个中文串，改成英文枚举需要一次迁移，
     * 属于 Phase 2 的 schema 治理范围，这里先沿用同一个字面量以免出现第三个取值。
     */
    public static final String CONVERT_BROKEN = "待修复";

    public static ReplayDecision noOfficialCases() {
        return new ReplayDecision(false, null,
                "该题没有官方用例，回放无法进行；转换状态保持不变");
    }

    public static ReplayDecision missingTemplate() {
        return new ReplayDecision(false, CONVERT_BROKEN,
                "题目缺少起步模板（main_template），无法回放");
    }

    public static ReplayDecision passed() {
        return new ReplayDecision(true, CONVERT_OK, "起步模板通过了全部官方用例");
    }

    public static ReplayDecision failed(Verdict verdict) {
        return new ReplayDecision(false, CONVERT_BROKEN,
                "起步模板未能通过全部官方用例（" + (verdict == null ? "判题未产出结果" : verdict.name()) + "）");
    }

    /** 把三件事实折叠成判定；未知/缺省的组合一律按「不能判为通过」处理。 */
    public static ReplayDecision of(boolean hasOfficialCases, boolean templatePresent, Verdict verdict) {
        if (!hasOfficialCases) {
            return noOfficialCases();
        }
        if (!templatePresent) {
            return missingTemplate();
        }
        return verdict == Verdict.AC ? passed() : failed(verdict);
    }
}
