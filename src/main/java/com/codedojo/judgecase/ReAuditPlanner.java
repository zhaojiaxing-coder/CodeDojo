package com.codedojo.judgecase;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.codedojo.judge.engine.JudgeEngine;
import com.codedojo.judge.language.JavaLanguage;
import com.codedojo.judge.model.CaseInput;
import com.codedojo.judge.model.JudgeReport;
import com.codedojo.judge.model.OutputNormalizer;
import com.codedojo.judge.model.RunReport;
import com.codedojo.mapper.JudgeCaseMapper;
import com.codedojo.mapper.ReferenceSolutionMapper;
import com.codedojo.model.entity.question.JudgeCase;
import com.codedojo.model.entity.question.Question;
import com.codedojo.model.entity.question.ReferenceSolution;
import com.codedojo.model.enums.Verdict;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * 重审计的「只读计算」阶段：不写任何一列，只回答「如果现在重审，会发生什么」。
 *
 * <p>它取代了原先 {@code ReplayValidator} 与 {@code ConsensusAuditor} 里「边算边写」的逻辑；
 * 后者有两个直接后果：一是 dry-run 无从实现，二是算到一半失败会留下半改状态
 * （ConsensusAuditor 先把全部 AI 用例停用，再因为锚定不足提前 return）。
 *
 * <p>已知的保守行为（与改造前保持一致，未擅自更改）：题目没有任何官方用例时，
 * 全部参考解都视为「已锚定」。这是一个真空通过的口子，是否收紧需要单独决策。
 */
@Component
public class ReAuditPlanner {

    private final JudgeCaseMapper judgeCaseMapper;
    private final ReferenceSolutionMapper referenceSolutionMapper;
    private final JudgeEngine judgeEngine;
    private final JavaLanguage javaLanguage;

    public ReAuditPlanner(JudgeCaseMapper judgeCaseMapper,
                          ReferenceSolutionMapper referenceSolutionMapper,
                          JudgeEngine judgeEngine,
                          JavaLanguage javaLanguage) {
        this.judgeCaseMapper = judgeCaseMapper;
        this.referenceSolutionMapper = referenceSolutionMapper;
        this.judgeEngine = judgeEngine;
        this.javaLanguage = javaLanguage;
    }

    public AuditPlan plan(Question question) {
        Long questionId = question.getId();
        List<JudgeCase> officials = casesWithSource(questionId, CaseSource.OFFICIAL);
        List<JudgeCase> aiCases = casesWithSource(questionId, CaseSource.AI);

        ReplayDecision replay = replayDecision(question, officials);

        List<ReferenceSolution> refs = referenceSolutionMapper.selectList(
                new QueryWrapper<ReferenceSolution>().eq("question_id", questionId));
        List<ReferenceSolution> anchored = anchor(refs, officials);

        List<String> blocked = new ArrayList<>();
        if (anchored.size() < 2) {
            blocked.add("锚定参考解 " + anchored.size() + " 条（共识审计需要 ≥ 2 条能通过全部官方用例的参考解）");
        }
        if (replay.convertStatus() == null) {
            blocked.add(replay.reason());
        }

        List<AuditPlan.CaseProjection> projections = new ArrayList<>();
        for (JudgeCase tc : aiCases) {
            projections.add(project(anchored, tc));
        }

        return new AuditPlan(questionId, question.getConvertStatus(), replay.convertStatus(),
                replay.reason(), projections, anchored.size(), blocked);
    }

    private ReplayDecision replayDecision(Question question, List<JudgeCase> officials) {
        boolean hasOfficials = !officials.isEmpty();
        String template = question.getMainTemplate();
        boolean templatePresent = template != null && !template.isBlank();
        if (!hasOfficials) {
            return ReplayDecision.noOfficialCases();
        }
        if (!templatePresent) {
            return ReplayDecision.missingTemplate();
        }
        JudgeReport report = judgeEngine.judge(javaLanguage, template, inputsOf(officials));
        return ReplayDecision.of(true, true, report.getVerdict());
    }

    /** 参考解锚定：必须全部官方示例 AC；没有任何官方示例时全部视为锚定（沿用旧行为）。 */
    private List<ReferenceSolution> anchor(List<ReferenceSolution> refs, List<JudgeCase> officials) {
        List<CaseInput> officialInputs = inputsOf(officials);
        List<ReferenceSolution> anchored = new ArrayList<>();
        for (ReferenceSolution ref : refs) {
            if (ref.getCode() == null || ref.getCode().isBlank()) {
                continue;
            }
            if (officialInputs.isEmpty()) {
                anchored.add(ref);
                continue;
            }
            if (judgeEngine.judge(javaLanguage, ref.getCode(), officialInputs).getVerdict() == Verdict.AC) {
                anchored.add(ref);
            }
        }
        return anchored;
    }

    private AuditPlan.CaseProjection project(List<ReferenceSolution> anchored, JudgeCase tc) {
        List<ConsensusDecision.ReferenceRun> runs = new ArrayList<>();
        if (anchored.size() >= 2) {
            for (ReferenceSolution ref : anchored) {
                RunReport run = judgeEngine.run(javaLanguage, ref.getCode(), tc.getInputText());
                runs.add(run.getVerdict() == Verdict.AC
                        ? ConsensusDecision.ReferenceRun.ok(OutputNormalizer.normalize(run.getStdout()))
                        : ConsensusDecision.ReferenceRun.failed());
            }
        }
        ConsensusDecision decision = ConsensusDecision.of(anchored.size(), runs);
        return new AuditPlan.CaseProjection(
                tc.getId(),
                tc.getEnabled(),
                decision.enabled(),
                tc.getConfidence(),
                decision.confidence(),
                tc.getExpectedOutput(),
                decision.expectedOutput(),
                decision.reason());
    }

    private List<JudgeCase> casesWithSource(Long questionId, String source) {
        return judgeCaseMapper.selectList(new QueryWrapper<JudgeCase>()
                .eq("question_id", questionId)
                .eq("source", source)
                .orderByAsc("id"));
    }

    private List<CaseInput> inputsOf(List<JudgeCase> cases) {
        return cases.stream()
                .map(c -> new CaseInput(c.getInputText(), c.getExpectedOutput()))
                .toList();
    }
}
