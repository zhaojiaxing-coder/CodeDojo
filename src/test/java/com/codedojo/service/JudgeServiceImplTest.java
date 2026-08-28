package com.codedojo.service;

import com.codedojo.judge.engine.JudgeEngine;
import com.codedojo.judge.language.JavaLanguage;
import com.codedojo.judge.language.JavaScriptLanguage;
import com.codedojo.judge.language.LanguageRegistry;
import com.codedojo.judge.model.CaseInput;
import com.codedojo.judge.model.JudgeReport;
import com.codedojo.mapper.JudgeCaseMapper;
import com.codedojo.mapper.QuestionMapper;
import com.codedojo.model.dto.judge.CaseResult;
import com.codedojo.model.entity.question.JudgeCase;
import com.codedojo.model.entity.question.Question;
import com.codedojo.model.enums.Verdict;
import com.codedojo.service.judge.impl.JudgeServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 老 /api/judge 入口也应跟随 LanguageRegistry 多语言解析，而不是写死 Java。
 */
class JudgeServiceImplTest {

    private QuestionMapper questionMapper;
    private JudgeCaseMapper judgeCaseMapper;
    private JudgeEngine judgeEngine;
    private JudgeServiceImpl service;

    @BeforeEach
    void setUp() {
        questionMapper = mock(QuestionMapper.class);
        judgeCaseMapper = mock(JudgeCaseMapper.class);
        judgeEngine = mock(JudgeEngine.class);
        LanguageRegistry registry = new LanguageRegistry(
                List.of(new JavaLanguage(), new JavaScriptLanguage()));
        service = new JudgeServiceImpl(questionMapper, judgeCaseMapper, judgeEngine, registry);
    }

    @Test
    void judgeResolvesLanguageThroughRegistry() {
        Question q = new Question();
        q.setId(1L);
        q.setSlug("two-sum");
        q.setConvertStatus("ok");
        when(questionMapper.selectOne(any())).thenReturn(q);

        JudgeCase tc = new JudgeCase();
        tc.setId(10L);
        tc.setInputText("1 2");
        tc.setExpectedOutput("3");
        when(judgeCaseMapper.selectList(any())).thenReturn(List.of(tc));

        JudgeReport report = new JudgeReport(Verdict.AC, List.of(new CaseResult(Verdict.AC, "3", 1L)), null);
        when(judgeEngine.judge(any(), any(), anyList())).thenReturn(report);

        JudgeReport result = service.judge("two-sum", "const fs = require('fs');", "javascript");

        assertThat(result.getVerdict()).isEqualTo(Verdict.AC);
        verify(judgeEngine).judge(
                argThat(lang -> lang.name().equals("JavaScript")),
                eq("const fs = require('fs');"),
                anyList()
        );
    }
}
