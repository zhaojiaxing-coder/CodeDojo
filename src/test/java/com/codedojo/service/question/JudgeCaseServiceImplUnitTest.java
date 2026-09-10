package com.codedojo.service.question;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.codedojo.judgecase.ConsensusAuditor;
import com.codedojo.judgecase.ReplayValidator;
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
 */
class JudgeCaseServiceImplUnitTest {

    private final QuestionMapper questionMapper = mock(QuestionMapper.class);
    private final JudgeCaseMapper judgeCaseMapper = mock(JudgeCaseMapper.class);
    private final ReplayValidator replayValidator = mock(ReplayValidator.class);
    private final ConsensusAuditor consensusAuditor = mock(ConsensusAuditor.class);
    private final QuestionService questionService = mock(QuestionService.class);

    private final JudgeCaseServiceImpl service = new JudgeCaseServiceImpl(
            questionMapper, judgeCaseMapper, replayValidator, consensusAuditor, questionService);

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
    void reAuditEvictsQuestionCache() {
        Question q = new Question();
        q.setId(3L);
        q.setSlug("some-slug");
        q.setConvertStatus("ok");
        when(questionMapper.selectOne(any(QueryWrapper.class))).thenReturn(q);
        when(replayValidator.validate(3L)).thenReturn(true);
        when(judgeCaseMapper.selectList(any(QueryWrapper.class))).thenReturn(List.of());
        when(questionMapper.selectById(3L)).thenReturn(q);

        service.reAudit("some-slug");

        verify(consensusAuditor).audit(3L);
        verify(questionService).evictAll();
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
