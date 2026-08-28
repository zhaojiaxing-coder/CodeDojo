package com.codedojo.judgecase;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.codedojo.judge.model.CaseInput;
import com.codedojo.judge.language.JavaLanguage;
import com.codedojo.judge.engine.JudgeEngine;
import com.codedojo.judge.model.JudgeReport;
import com.codedojo.judge.model.OutputNormalizer;
import com.codedojo.judge.model.RunReport;
import com.codedojo.mapper.ReferenceSolutionMapper;
import com.codedojo.mapper.JudgeCaseMapper;
import com.codedojo.model.entity.question.ReferenceSolution;
import com.codedojo.model.entity.question.JudgeCase;
import com.codedojo.model.enums.Verdict;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 共识自省：先锚定参考解（AC 官方示例），再对每个 AI 输入跑所有参考解，
 * 全一致 → 写 expected_output + confidence=consensus；否则 → suspect + 禁用。
 */
@Component
public class ConsensusAuditor {

    public static final String SOURCE_OFFICIAL = "official";
    public static final String SOURCE_AI = "ai";
    public static final String CONFIDENCE_CONSENSUS = "consensus";
    public static final String CONFIDENCE_SUSPECT = "suspect";

    private final ReferenceSolutionMapper referenceSolutionMapper;
    private final JudgeCaseMapper judgeCaseMapper;
    private final JudgeEngine judgeEngine;
    private final JavaLanguage javaLanguage;

    public ConsensusAuditor(ReferenceSolutionMapper referenceSolutionMapper,
                            JudgeCaseMapper judgeCaseMapper, JudgeEngine judgeEngine,
                            JavaLanguage javaLanguage) {
        this.referenceSolutionMapper = referenceSolutionMapper;
        this.judgeCaseMapper = judgeCaseMapper;
        this.judgeEngine = judgeEngine;
        this.javaLanguage = javaLanguage;
    }

    public void audit(Long questionId) {
        // 审计开始先把全部 AI 用例标记为不可判题；只有本次通过共识的才会被重新启用。
        // 这样即使参考解不足导致早退，旧的启用状态也不会残留生效。
        List<JudgeCase> allAi = judgeCaseMapper.selectList(new QueryWrapper<JudgeCase>()
                .eq("question_id", questionId).eq("source", SOURCE_AI));
        for (JudgeCase tc : allAi) {
            if (tc.getEnabled() != null && tc.getEnabled() == 1) {
                tc.setEnabled(0);
                judgeCaseMapper.updateById(tc);
            }
        }

        List<ReferenceSolution> refs = referenceSolutionMapper.selectList(
                new QueryWrapper<ReferenceSolution>().eq("question_id", questionId));
        if (refs.isEmpty()) {
            return;
        }
        List<JudgeCase> officials = judgeCaseMapper.selectList(new QueryWrapper<JudgeCase>()
                .eq("question_id", questionId).eq("source", SOURCE_OFFICIAL));
        List<CaseInput> officialInputs = officials.stream()
                .map(c -> new CaseInput(c.getInputText(), c.getExpectedOutput()))
                .toList();

        // ① 锚定：参考解必须 AC 全部官方示例
        List<ReferenceSolution> anchored = new ArrayList<>();
        for (ReferenceSolution ref : refs) {
            if (ref.getCode() == null || ref.getCode().isBlank()) {
                continue;
            }
            if (officialInputs.isEmpty()) {
                anchored.add(ref);
                continue;
            }
            JudgeReport report = judgeEngine.judge(javaLanguage, ref.getCode(), officialInputs);
            if (report.getVerdict() == Verdict.AC) {
                anchored.add(ref);
            }
        }
        if (anchored.size() < 2) {
            return; // 参考解不足，无法形成共识
        }

        List<JudgeCase> aiCases = judgeCaseMapper.selectList(new QueryWrapper<JudgeCase>()
                .eq("question_id", questionId).eq("source", SOURCE_AI));
        for (JudgeCase tc : aiCases) {
            auditCase(anchored, tc);
        }
    }

    private void auditCase(List<ReferenceSolution> anchored, JudgeCase tc) {
        Set<String> outputs = new LinkedHashSet<>();
        String last = null;
        boolean failed = false;
        for (ReferenceSolution ref : anchored) {
            RunReport report = judgeEngine.run(javaLanguage, ref.getCode(), tc.getInputText());
            if (report.getVerdict() != Verdict.AC) {
                failed = true;
                break;
            }
            String out = OutputNormalizer.normalize(report.getStdout());
            outputs.add(out);
            last = out;
        }
        if (failed || outputs.size() != 1) {
            tc.setConfidence(CONFIDENCE_SUSPECT);
            tc.setEnabled(0);
        } else {
            tc.setExpectedOutput(last);
            tc.setConfidence(CONFIDENCE_CONSENSUS);
            tc.setEnabled(1);
        }
        judgeCaseMapper.updateById(tc);
    }
}
