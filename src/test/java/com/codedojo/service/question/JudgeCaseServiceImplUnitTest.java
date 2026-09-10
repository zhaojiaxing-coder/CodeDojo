package com.codedojo.service.question;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.codedojo.judgecase.AuditPlan;
import com.codedojo.judgecase.ReAuditApplier;
import com.codedojo.judgecase.ReAuditPlanner;
import com.codedojo.mapper.JudgeCaseMapper;
import com.codedojo.mapper.QuestionMapper;
import com.codedojo.model.entity.question.JudgeCase;
import com.codedojo.model.entity.question.Question;
import com.codedojo.service.question.impl.JudgeCaseServiceImpl;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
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

    private final QuestionMapper questionMapper = mock(QuestionMapper.class);
    private final JudgeCaseMapper judgeCaseMapper = mock(JudgeCaseMapper.class);
    private final ReAuditPlanner reAuditPlanner = mock(ReAuditPlanner.class);
    private final ReAuditApplier reAuditApplier = mock(ReAuditApplier.class);
    private final QuestionService questionService = mock(QuestionService.class);

    private final JudgeCaseServiceImpl service = new JudgeCaseServiceImpl(
            questionMapper, judgeCaseMapper, reAuditPlanner, reAuditApplier, questionService);

    private JudgeCase existingCase() {
        JudgeCase tc = new JudgeCase();
        tc.setId(11L);
        tc.setQuestionId(3L);
        tc.setInputText("1 2");
        tc.setExpectedOutput("3");
        tc.setSource(JudgeCaseService.SOURCE_MANUAL);
        tc.setConfidence(JudgeCaseService.CONFIDENCE_PENDING);
        tc.setEnabled(0);
        return tc;
    }

    @Test
    void approveEvictsQuestionCache() {
        when(judgeCaseMapper.selectById(11L)).thenReturn(existingCase());

        service.approve(11L);

        verify(questionService).evictAll();
    }

    @Test
    void rejectEvictsQuestionCache() {
        when(judgeCaseMapper.selectById(11L)).thenReturn(existingCase());

        service.reject(11L);

        verify(questionService).evictAll();
    }

    @Test
    void applyReAuditEvictsQuestionCache() {
        Question q = stubQuestion();
        AuditPlan plan = new AuditPlan(3L, "ok", "ok", "起步模板通过了全部官方用例",
                List.of(), 0, List.of());
        when(reAuditPlanner.plan(q)).thenReturn(plan);

        service.reAudit("some-slug", false);

        verify(reAuditApplier).apply(plan);
        verify(questionService).evictAll();
    }

    @Test
    void dryRunReAuditNeitherAppliesNorEvictsCache() {
        Question q = stubQuestion();
        AuditPlan plan = new AuditPlan(3L, "ok", "ok", "起步模板通过了全部官方用例",
                List.of(), 0, List.of());
        when(reAuditPlanner.plan(q)).thenReturn(plan);

        var result = service.reAudit("some-slug", true);

        assertThat(result.isDryRun()).isTrue();
        verify(reAuditApplier, never()).apply(any());
        verify(questionService, never()).evictAll();
    }

    private Question stubQuestion() {
        Question q = new Question();
        q.setId(3L);
        q.setSlug("some-slug");
        q.setConvertStatus("ok");
        when(questionMapper.selectOne(any(QueryWrapper.class))).thenReturn(q);
        return q;
    }

    @Test
    void addDoesNotEvictBecausePendingCaseIsNotVisible() {
        Question q = new Question();
        q.setId(3L);
        q.setSlug("some-slug");
        when(questionMapper.selectOne(any(QueryWrapper.class))).thenReturn(q);

        service.add("some-slug", new com.codedojo.model.dto.question.JudgeCaseRequest());

        verify(questionService, never()).evictAll();
    }

    @Test
    void normalUserDoesNotSeeHiddenCases() {
        Question q = new Question();
        q.setId(3L);
        q.setSlug("some-slug");
        when(questionMapper.selectOne(any(QueryWrapper.class))).thenReturn(q);
        JudgeCase official = existingCase();
        official.setSource(JudgeCaseService.SOURCE_OFFICIAL);
        when(judgeCaseMapper.selectList(any(QueryWrapper.class))).thenReturn(List.of(official));

        List<com.codedojo.model.dto.question.JudgeCaseVO> vos = service.list("some-slug", false);

        assertThat(vos).hasSize(1);
        assertThat(vos.get(0).getConfidence()).isNull();
        assertThat(vos.get(0).getEnabled()).isNull();
        assertThat(vos.get(0).getInputText()).isEqualTo("1 2");
    }
}
