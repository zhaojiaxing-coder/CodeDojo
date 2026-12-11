package com.codedojo.question.judgecase.application;

import com.codedojo.common.BizException;
import com.codedojo.question.support.QuestionCacheInvalidator;
import com.codedojo.question.support.QuestionLookupService;
import com.codedojo.question.judgecase.domain.AuditPlan;
import com.codedojo.question.judgecase.policy.ReAuditApplier;
import com.codedojo.question.judgecase.policy.ReAuditPlanner;
import com.codedojo.question.mapper.JudgeCaseMapper;
import com.codedojo.question.model.entity.JudgeCase;
import com.codedojo.question.model.entity.Question;
import com.codedojo.question.judgecase.application.JudgeCaseServiceImpl;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * BUG-010：审核/重审会改写用例与题目状态，题目详情缓存必须一起失效，
 * 否则 examples 会继续返回旧数据。
 *
 * <p>re-audit 改造后（默认 dry-run）多一条语义：dry-run 不改数据，因此也不该失效缓存。
 */
class JudgeCaseServiceImplUnitTest {

    private final JudgeCaseMapper judgeCaseMapper = mock(JudgeCaseMapper.class);
    private final ReAuditPlanner reAuditPlanner = mock(ReAuditPlanner.class);
    private final ReAuditApplier reAuditApplier = mock(ReAuditApplier.class);
    private final QuestionLookupService questionLookupService = mock(QuestionLookupService.class);
    private final QuestionCacheInvalidator questionCacheInvalidator = mock(QuestionCacheInvalidator.class);

    private final JudgeCaseServiceImpl service = new JudgeCaseServiceImpl(
            judgeCaseMapper, reAuditPlanner, reAuditApplier, questionLookupService, questionCacheInvalidator);

    private JudgeCase existingCase() {
        JudgeCase judgeCase = new JudgeCase();
        judgeCase.setId(11L);
        judgeCase.setQuestionId(3L);
        judgeCase.setInputText("1 2");
        judgeCase.setExpectedOutput("3");
        judgeCase.setSource(JudgeCaseService.SOURCE_MANUAL);
        judgeCase.setConfidence(JudgeCaseService.CONFIDENCE_PENDING);
        judgeCase.setEnabled(0);
        return judgeCase;
    }

    @Test
    void approveEvictsQuestionCache() {
        when(judgeCaseMapper.selectById(11L)).thenReturn(existingCase());

        service.approve(11L);

        verify(questionCacheInvalidator).evictDetail(3L);
    }

    @Test
    void rejectEvictsQuestionCache() {
        when(judgeCaseMapper.selectById(11L)).thenReturn(existingCase());

        service.reject(11L);

        verify(questionCacheInvalidator).evictDetail(3L);
    }

    @Test
    void applyReAuditEvictsQuestionCache() {
        Question question = stubQuestion();
        AuditPlan plan = new AuditPlan(3L, "ok", "ok", "起步模板通过了全部官方用例",
                List.of(), 0, List.of());
        when(reAuditPlanner.plan(question)).thenReturn(plan);

        service.reAudit("some-slug", false);

        verify(reAuditApplier).apply(plan);
        verify(questionCacheInvalidator).evictCatalog();
    }

    @Test
    void dryRunReAuditNeitherAppliesNorEvictsCache() {
        Question question = stubQuestion();
        AuditPlan plan = new AuditPlan(3L, "ok", "ok", "起步模板通过了全部官方用例",
                List.of(), 0, List.of());
        when(reAuditPlanner.plan(question)).thenReturn(plan);

        var result = service.reAudit("some-slug", true);

        assertThat(result.isDryRun()).isTrue();
        verify(reAuditApplier, never()).apply(any());
        verify(questionCacheInvalidator, never()).evictCatalog();
    }

    /** 预演被阻塞时真跑必须拒绝：落库会批量停用 AI 用例，而参考解管线冻结，状态不可恢复。 */
    @Test
    void blockedReAuditWithoutDryRunIsRejectedAndWritesNothing() {
        Question question = stubQuestion();
        String blockedReason = "锚定参考解 1 条（共识审计需要 ≥ 2 条能通过全部官方用例的参考解）";
        AuditPlan plan = new AuditPlan(3L, "ok", null, blockedReason,
                List.of(), 1, List.of(blockedReason));
        when(reAuditPlanner.plan(question)).thenReturn(plan);

        assertThatThrownBy(() -> service.reAudit("some-slug", false))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("重审被拒绝")
                .hasMessageContaining(blockedReason);

        verify(reAuditApplier, never()).apply(any());
        verify(questionCacheInvalidator, never()).evictCatalog();
    }

    /** 阻塞只拦住写入；dry-run 的预演结果仍要返回，用户才能看到被什么挡住。 */
    @Test
    void blockedReAuditStillProjectsWhenDryRun() {
        Question question = stubQuestion();
        String blockedReason = "锚定参考解 0 条（共识审计需要 ≥ 2 条能通过全部官方用例的参考解）";
        AuditPlan plan = new AuditPlan(3L, "ok", null, blockedReason,
                List.of(), 0, List.of(blockedReason));
        when(reAuditPlanner.plan(question)).thenReturn(plan);

        var result = service.reAudit("some-slug", true);

        assertThat(result.isDryRun()).isTrue();
        assertThat(result.getBlockedReasons()).containsExactly(blockedReason);
        verify(reAuditApplier, never()).apply(any());
        verify(questionCacheInvalidator, never()).evictCatalog();
    }

    private Question stubQuestion() {
        Question question = new Question();
        question.setId(3L);
        question.setSlug("some-slug");
        question.setConvertStatus("ok");
        when(questionLookupService.requireQuestion("some-slug")).thenReturn(question);
        return question;
    }

    @Test
    void addDoesNotEvictBecausePendingCaseIsNotVisible() {
        Question question = new Question();
        question.setId(3L);
        question.setSlug("some-slug");
        when(questionLookupService.requireQuestion("some-slug")).thenReturn(question);

        service.add("some-slug", new com.codedojo.question.judgecase.model.dto.JudgeCaseRequest());

        verify(questionCacheInvalidator, never()).evictDetail(any());
        verify(questionCacheInvalidator, never()).evictCatalog();
    }

    @Test
    void normalUserDoesNotSeeHiddenCases() {
        Question question = new Question();
        question.setId(3L);
        question.setSlug("some-slug");
        when(questionLookupService.requireQuestion("some-slug")).thenReturn(question);
        JudgeCase official = existingCase();
        official.setSource(JudgeCaseService.SOURCE_OFFICIAL);
        when(judgeCaseMapper.selectList(any())).thenReturn(List.of(official));

        List<com.codedojo.question.judgecase.model.dto.JudgeCaseVO> judgeCaseVOs = service.list("some-slug", false);

        assertThat(judgeCaseVOs).hasSize(1);
        assertThat(judgeCaseVOs.get(0).getConfidence()).isNull();
        assertThat(judgeCaseVOs.get(0).getEnabled()).isNull();
        assertThat(judgeCaseVOs.get(0).getInputText()).isEqualTo("1 2");
    }
}
