package com.codedojo.question.judgecase.application;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.codedojo.question.judgecase.domain.CaseConfidence;
import com.codedojo.question.judgecase.domain.CaseSource;
import com.codedojo.question.judgecase.model.dto.ReAuditVO;
import com.codedojo.question.judgecase.model.dto.JudgeCaseRequest;
import com.codedojo.question.judgecase.model.dto.JudgeCaseVO;
import com.codedojo.question.model.entity.JudgeCase;

import java.util.List;

public interface JudgeCaseService {

    // 取值收敛到 CaseSource / CaseConfidence 两个权威类；这里保留同样的常量名，
    // 避免调用点散落字符串字面量（写错一个字符串 = 用例静默地不参与判题）。
    String SOURCE_MANUAL = CaseSource.MANUAL;
    String SOURCE_OFFICIAL = CaseSource.OFFICIAL;
    String SOURCE_AI = CaseSource.AI;
    String CONFIDENCE_SINGLE = CaseConfidence.SINGLE;
    /** 手动用例提交后默认状态：待管理员审核，不参与正式判题。 */
    String CONFIDENCE_PENDING = CaseConfidence.PENDING;
    /** 管理员审核通过的手动用例，参与正式判题。 */
    String CONFIDENCE_APPROVED = CaseConfidence.APPROVED;
    /** 管理员驳回的手动用例。 */
    String CONFIDENCE_REJECTED = CaseConfidence.REJECTED;
    /** 共识审计通过、参与正式判题的 AI 用例。 */
    String CONFIDENCE_CONSENSUS = CaseConfidence.CONSENSUS;
    /** 共识审计未通过、被停用的 AI 用例。 */
    String CONFIDENCE_SUSPECT = CaseConfidence.SUSPECT;

    /**
     * 用例列表：普通用户只看题目自带的官方示例（隐藏用例与审核字段不下发），
     * 管理员传 includeHidden=true 看全量。
     */
    List<JudgeCaseVO> list(String slug, boolean includeHidden);

    JudgeCaseVO add(String slug, JudgeCaseRequest request);

    /** 管理员审核：通过 → enabled=1, confidence=approved。 */
    JudgeCaseVO approve(Long caseId);

    /** 管理员审核：驳回 → enabled=0（保留供查看）。 */
    JudgeCaseVO reject(Long caseId);

    /**
     * 重审：重跑回放校验与共识审计。
     *
     * <p>{@code dryRun=true}（默认）只返回「会发生什么」，一列都不写；
     * {@code dryRun=false} 才把计划落库。两种模式共用同一份计算，因此结果必然一致。
     */
    ReAuditVO reAudit(String slug, boolean dryRun);

    /**
     * 可信用例查询条件：enabled=1 且 (source=official 或 confidence in consensus/approved)。
     * official/共识/已审核用例才允许参与正式判题；manual/pending/single/suspect 一律排除。
     *
     * <p>不带题号的重载给「跨题目」的场景用（每日一题要算出整个可判题题池）；
     * 两者共用同一份条件，避免「哪里算可判题」出现第二份定义。
     */
    public static QueryWrapper<JudgeCase> trustedCases(Long questionId) {
        return trustedCases().eq("question_id", questionId);
    }

    /** 与题号无关的可信用例条件，语义同 {@link #trustedCases(Long)}。 */
    public static QueryWrapper<JudgeCase> trustedCases() {
        return new QueryWrapper<JudgeCase>()
                .eq("enabled", 1)
                .and(wrapper -> wrapper.eq("source", SOURCE_OFFICIAL)
                        .or()
                        .in("confidence", List.of("consensus", CONFIDENCE_APPROVED)));
    }

    /**
     * 公开用例查询条件：题目自带、且仍然启用的官方示例。
     * 只给展示用的读接口（题目详情 examples、用例列表），判题请用 {@link #trustedCases}。
     *
     * <p>{@code enabled=1} 不能省：管理员可以把一条 official 用例驳回（{@code reject}
     * 置 enabled=0），而 {@code runOfficial} 查的是「official AND enabled=1」。
     * 少了这个条件，被驳回的用例会继续当「示例」展示却永远不参与判题——
     * 用户照着示例调，判题却当它不存在。
     */
    static QueryWrapper<JudgeCase> publicCases(Long questionId) {
        return new QueryWrapper<JudgeCase>()
                .eq("question_id", questionId)
                .eq("source", SOURCE_OFFICIAL)
                .eq("enabled", 1);
    }
}
