package com.codedojo.question.judgecase.policy;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.codedojo.question.judgecase.domain.AuditPlan;
import com.codedojo.question.persistence.JudgeCaseMapper;
import com.codedojo.question.persistence.QuestionMapper;
import com.codedojo.question.model.entity.JudgeCase;
import com.codedojo.question.model.entity.Question;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 把 {@link AuditPlan} 落地：单一事务，只写计划里明确列出的行。
 *
 * <p>「先算后写」的意义在这里兑现：计算阶段（可能跑几十次判题、可能失败或超时）
 * 完全不碰数据库，因此不存在「算到一半留下半改状态」；落地阶段只有 UPDATE，
 * 要么全成要么全不成。
 */
@Slf4j
@Component
public class ReAuditApplier {

    private final QuestionMapper questionMapper;
    private final JudgeCaseMapper judgeCaseMapper;

    public ReAuditApplier(QuestionMapper questionMapper, JudgeCaseMapper judgeCaseMapper) {
        this.questionMapper = questionMapper;
        this.judgeCaseMapper = judgeCaseMapper;
    }

    @Transactional
    public void apply(AuditPlan plan) {
        if (plan.convertStatusChanges()) {
            Question question = new Question();
            question.setId(plan.questionId());
            question.setConvertStatus(plan.projectedConvertStatus());
            questionMapper.updateById(question);
        }
        for (AuditPlan.CaseProjection projection : plan.changes()) {
            LambdaUpdateWrapper<JudgeCase> update = new LambdaUpdateWrapper<JudgeCase>()
                    .eq(JudgeCase::getId, projection.caseId())
                    .set(JudgeCase::getEnabled, projection.toEnabled());
            if (projection.confidenceChanges()) {
                update.set(JudgeCase::getConfidence, projection.toConfidence());
            }
            if (projection.expectedOutputChanges()) {
                update.set(JudgeCase::getExpectedOutput, projection.toExpectedOutput());
            }
            judgeCaseMapper.update(null, update);
        }
        log.info("re-audit applied: questionId={} convertStatus={} changedCases={}",
                plan.questionId(), plan.projectedConvertStatus(), plan.changes().size());
    }
}
