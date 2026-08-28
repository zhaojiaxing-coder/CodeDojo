package com.codedojo.judgecase;

import com.codedojo.judge.engine.JudgeEngine;
import com.codedojo.judge.language.JavaLanguage;
import com.codedojo.judge.model.CaseInput;
import com.codedojo.judge.model.JudgeReport;
import com.codedojo.judge.model.RunReport;
import com.codedojo.mapper.JudgeCaseMapper;
import com.codedojo.mapper.ReferenceSolutionMapper;
import com.codedojo.model.dto.judge.CaseResult;
import com.codedojo.model.entity.question.JudgeCase;
import com.codedojo.model.entity.question.ReferenceSolution;
import com.codedojo.model.enums.Verdict;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 共识审计的「先禁用、后按共识启用」语义：
 * 参考解不足或早退时，旧的启用状态必须被清除，不能残留参与判题。
 * 注意：每个测试必须使用新建的 JudgeCase 实例（审计会改写 enabled/confidence）。
 */
class ConsensusAuditorUnitTest {

    private ReferenceSolutionMapper referenceSolutionMapper;
    private JudgeCaseMapper judgeCaseMapper;
    private JudgeEngine judgeEngine;
    private ConsensusAuditor auditor;

    private static final long QID = 1L;

    @BeforeEach
    void setUp() {
        referenceSolutionMapper = mock(ReferenceSolutionMapper.class);
        judgeCaseMapper = mock(JudgeCaseMapper.class);
        judgeEngine = mock(JudgeEngine.class);
        auditor = new ConsensusAuditor(referenceSolutionMapper, judgeCaseMapper, judgeEngine, new JavaLanguage());
    }

    @Test
    void disablesAiCasesEvenWhenNoReferenceSolution() {
        JudgeCase aiCase = aiCase(1);
        when(referenceSolutionMapper.selectList(any())).thenReturn(List.of());
        when(judgeCaseMapper.selectList(any())).thenReturn(List.of(aiCase));

        auditor.audit(QID);

        // 无参考解 → 早退，但 AI 用例必须已被禁用
        ArgumentCaptor<JudgeCase> captor = ArgumentCaptor.forClass(JudgeCase.class);
        verify(judgeCaseMapper, times(1)).updateById(captor.capture());
        assertThat(captor.getValue().getEnabled()).isZero();
    }

    @Test
    void keepsAiCasesDisabledWhenReferenceSolutionsInsufficient() {
        JudgeCase aiCase = aiCase(1);
        when(referenceSolutionMapper.selectList(any())).thenReturn(List.of(ref("ok"), ref("bad")));
        when(judgeCaseMapper.selectList(any()))
                .thenReturn(List.of(aiCase))                        // ① 审计开始时禁用
                .thenReturn(List.of(officialCase()))                // ② 官方示例
                .thenReturn(List.of(aiCase));                       // ③ 逐条审计
        when(judgeEngine.judge(any(), any(), any()))
                .thenReturn(report(Verdict.AC))                     // ok 解 AC
                .thenReturn(report(Verdict.WA));                    // bad 解 WA

        auditor.audit(QID);

        // 只有禁用那一次更新；没有被重新启用
        ArgumentCaptor<JudgeCase> captor = ArgumentCaptor.forClass(JudgeCase.class);
        verify(judgeCaseMapper, times(1)).updateById(captor.capture());
        assertThat(captor.getValue().getEnabled()).isZero();
        assertThat(captor.getValue().getConfidence()).isEqualTo("single");
    }

    @Test
    void reenablesAiCaseWhenConsensusReached() {
        JudgeCase aiCase = aiCase(1);
        when(referenceSolutionMapper.selectList(any())).thenReturn(List.of(ref("r1"), ref("r2")));
        when(judgeCaseMapper.selectList(any()))
                .thenReturn(List.of(aiCase))
                .thenReturn(List.of(officialCase()))
                .thenReturn(List.of(aiCase));
        // 双解都 AC 官方示例
        when(judgeEngine.judge(any(), any(), any()))
                .thenReturn(report(Verdict.AC))
                .thenReturn(report(Verdict.AC));
        // 双解输出一致 → 共识
        when(judgeEngine.run(any(), any(), any()))
                .thenReturn(new RunReport(Verdict.AC, "42", "", 0))
                .thenReturn(new RunReport(Verdict.AC, "42", "", 0));

        auditor.audit(QID);

        ArgumentCaptor<JudgeCase> captor = ArgumentCaptor.forClass(JudgeCase.class);
        verify(judgeCaseMapper, times(2)).updateById(captor.capture());
        JudgeCase finalState = captor.getAllValues().get(1);
        assertThat(finalState.getEnabled()).isEqualTo(1);
        assertThat(finalState.getConfidence()).isEqualTo("consensus");
    }

    private static JudgeCase aiCase(Integer enabled) {
        JudgeCase tc = new JudgeCase();
        tc.setId(10L);
        tc.setQuestionId(QID);
        tc.setSource("ai");
        tc.setConfidence("single");
        tc.setEnabled(enabled);
        return tc;
    }

    private static JudgeCase officialCase() {
        JudgeCase tc = new JudgeCase();
        tc.setId(1L);
        tc.setQuestionId(QID);
        tc.setInputText("1");
        tc.setExpectedOutput("1");
        tc.setSource("official");
        tc.setConfidence("official");
        tc.setEnabled(1);
        return tc;
    }

    private static ReferenceSolution ref(String kind) {
        ReferenceSolution ref = new ReferenceSolution();
        ref.setQuestionId(QID);
        ref.setKind(kind);
        ref.setCode("public class Main { public static void main(String[] a) { System.out.println(42); } }");
        return ref;
    }

    private static JudgeReport report(Verdict v) {
        return new JudgeReport(v, List.of(new CaseResult(v, "42", 1)), null);
    }
}
