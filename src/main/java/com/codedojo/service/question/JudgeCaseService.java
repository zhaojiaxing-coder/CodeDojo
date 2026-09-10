package com.codedojo.service.question;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.codedojo.model.dto.plan.ReAuditResult;
import com.codedojo.model.dto.question.JudgeCaseRequest;
import com.codedojo.model.dto.question.JudgeCaseVO;
import com.codedojo.model.entity.question.JudgeCase;

import java.util.List;

public interface JudgeCaseService {

    String SOURCE_MANUAL = "manual";
    String SOURCE_OFFICIAL = "official";
    String CONFIDENCE_SINGLE = "single";
    /** 手动用例提交后默认状态：待管理员审核，不参与正式判题。 */
    String CONFIDENCE_PENDING = "pending";
    /** 管理员审核通过的手动用例，参与正式判题。 */
    String CONFIDENCE_APPROVED = "approved";
    /** 管理员驳回的手动用例。 */
    String CONFIDENCE_REJECTED = "rejected";

    /**
     * 用例列表：普通用户只看题目自带的官方示例（隐藏用例与审核字段不下发），
     * 管理员传 includeHidden=true 看全量。
     */
    List<JudgeCaseVO> list(String slug, boolean includeHidden);

    JudgeCaseVO add(String slug, JudgeCaseRequest req);

    /** 管理员审核：通过 → enabled=1, confidence=approved。 */
    JudgeCaseVO approve(Long caseId);

    /** 管理员审核：驳回 → enabled=0（保留供查看）。 */
    JudgeCaseVO reject(Long caseId);

    ReAuditResult reAudit(String slug);

    /**
     * 可信用例查询条件：enabled=1 且 (source=official 或 confidence in consensus/approved)。
     * official/共识/已审核用例才允许参与正式判题；manual/pending/single/suspect 一律排除。
     */
    static QueryWrapper<JudgeCase> trustedCases(Long questionId) {
        return new QueryWrapper<JudgeCase>()
                .eq("question_id", questionId)
                .eq("enabled", 1)
                .and(w -> w.eq("source", SOURCE_OFFICIAL)
                        .or()
                        .in("confidence", List.of("consensus", CONFIDENCE_APPROVED)));
    }

    /**
     * 公开用例查询条件：仅题目自带的官方示例。
     * 只给展示用的读接口（题目详情 examples、用例列表），判题请用 {@link #trustedCases}。
     */
    static QueryWrapper<JudgeCase> publicCases(Long questionId) {
        return new QueryWrapper<JudgeCase>()
                .eq("question_id", questionId)
                .eq("source", SOURCE_OFFICIAL);
    }
}
