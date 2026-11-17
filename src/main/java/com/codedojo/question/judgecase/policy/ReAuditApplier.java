package com.codedojo.question.judgecase.policy;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.codedojo.question.judgecase.domain.AuditPlan;
import com.codedojo.question.mapper.JudgeCaseMapper;
import com.codedojo.question.mapper.QuestionMapper;
import com.codedojo.question.model.entity.JudgeCase;
import com.codedojo.question.model.entity.Question;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** 把 AuditPlan 落地：单一事务，只写计划里明确列出的行。 */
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
            question.setConvertStatus(plan.targetConvertStatus());
            questionMapper.updateById(question);
        }
        for (AuditPlan.JudgeCaseChange change : plan.changes()) {
            LambdaUpdateWrapper<JudgeCase> update = new LambdaUpdateWrapper<JudgeCase>()
                    .eq(JudgeCase::getId, change.caseId())
                    .set(JudgeCase::getEnabled, change.toEnabled());
            if (change.confidenceChanges()) {
                update.set(JudgeCase::getConfidence, change.toConfidence());
            }
            if (change.expectedOutputChanges()) {
                update.set(JudgeCase::getExpectedOutput, change.toExpectedOutput());
            }
            judgeCaseMapper.update(null, update);
        }
        log.info("re-audit applied: questionId={} convertStatus={} changedCases={}",
                plan.questionId(), plan.targetConvertStatus(), plan.changes().size());
    }
}
