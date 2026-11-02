package com.codedojo.question.judgecase.domain;

/**
 * 用例可信度的规范取值。此前同一组字符串在四处各定义一份
 * （JudgeCaseService、ConsensusAuditor、schema 默认值、README），写错一个字符串的后果是
 * 这条用例静默地不参与判题，所以这里收敛成唯一来源。
 *
 * <p>语义（详见 docs/design-review-2026-09-10.md 第 2 节）：
 * <ul>
 *   <li>{@link #OFFICIAL} —— 题目自带的官方示例，天然可信</li>
 *   <li>{@link #CONSENSUS} —— AI 用例经「多参考解输出一致」审计通过，可信</li>
 *   <li>{@link #APPROVED} —— 人工候选经管理员审核通过，可信</li>
 *   <li>{@link #PENDING} —— 人工候选，待审核，不参与判题</li>
 *   <li>{@link #REJECTED} —— 审核驳回，不参与判题</li>
 *   <li>{@link #SUSPECT} —— 共识审计未通过，不参与判题</li>
 *   <li>{@link #SINGLE} —— 单一来源、未经交叉验证，不参与判题</li>
 * </ul>
 */
public final class CaseConfidence {

    public static final String OFFICIAL = "official";
    public static final String CONSENSUS = "consensus";
    public static final String APPROVED = "approved";
    public static final String PENDING = "pending";
    public static final String REJECTED = "rejected";
    public static final String SUSPECT = "suspect";
    public static final String SINGLE = "single";

    private CaseConfidence() {
    }
}
