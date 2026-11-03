package com.codedojo.question.judgecase.policy;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.codedojo.judge.engine.JudgeEngine;
import com.codedojo.judge.language.JavaLanguage;
import com.codedojo.judge.model.CaseInput;
import com.codedojo.judge.model.OutputNormalizer;
import com.codedojo.judge.model.RunReport;
import com.codedojo.question.judgecase.domain.AuditPlan;
import com.codedojo.question.judgecase.domain.CaseSource;
import com.codedojo.question.judgecase.domain.ConsensusDecision;
import com.codedojo.question.judgecase.domain.ReplayDecision;
import com.codedojo.question.mapper.JudgeCaseMapper;
import com.codedojo.question.mapper.ReferenceSolutionMapper;
import com.codedojo.question.model.entity.JudgeCase;
import com.codedojo.question.model.entity.Question;
import com.codedojo.question.model.entity.ReferenceSolution;
import com.codedojo.question.model.enums.Verdict;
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
        List<JudgeCase> officials = enabledCasesWithSource(questionId, CaseSource.OFFICIAL);
        List<JudgeCase> aiCases = casesWithSource(questionId, CaseSource.AI);

        List<ReferenceSolution> referenceSolutions = referenceSolutionMapper.selectList(
                new QueryWrapper<ReferenceSolution>().eq("question_id", questionId));
        List<ReferenceSolution> anchored = anchor(referenceSolutions, officials);

        ReplayDecision replay = replayDecision(officials, anchored);

        List<String> blocked = new ArrayList<>();
        if (anchored.size() < 2) {
            blocked.add("锚定参考解 " + anchored.size() + " 条（共识审计需要 ≥ 2 条能通过全部官方用例的参考解）");
        }
        if (replay.convertStatus() == null) {
            blocked.add(replay.reason());
        }

        List<AuditPlan.JudgeCaseChange> caseTransitions = new ArrayList<>();
        for (JudgeCase judgeCase : aiCases) {
            caseTransitions.add(toChange(anchored, judgeCase));
        }

        return new AuditPlan(questionId, question.getConvertStatus(), replay.convertStatus(),
                replay.reason(), caseTransitions, anchored.size(), blocked);
    }

    /**
     * 转换状态只由参考解决定，起步模板不参与。
     *
     * <p>起步模板（{@code question.main_template}）的真实内容是给编辑器用的空骨架，拿它当
     * 正确性 oracle 等于用一个从未打算解出题目的程序去判题，结论必然是「跑不过」——而
     * 「跑不过」会被写成 {@code 待修复}，判题随即拒绝该题，Java 侧又没有编辑题目的端点，
     * 一次 apply 就不可恢复。锚定参考解（能通过全部官方用例的那批）才是可用的证据。
     */
    private ReplayDecision replayDecision(List<JudgeCase> officials, List<ReferenceSolution> anchored) {
        if (officials.isEmpty()) {
            return ReplayDecision.noOfficialCases();
        }
        if (anchored.size() < 2) {
            return ReplayDecision.noUsableOracle(anchored.size());
        }
        return ReplayDecision.oraclePassed(anchored.size());
    }

    /** 参考解锚定：必须全部官方示例 AC；没有任何官方示例时全部视为锚定（沿用旧行为）。 */
    private List<ReferenceSolution> anchor(List<ReferenceSolution> referenceSolutions, List<JudgeCase> officials) {
        List<CaseInput> officialInputs = inputsOf(officials);
        List<ReferenceSolution> anchored = new ArrayList<>();
        for (ReferenceSolution reference : referenceSolutions) {
            if (reference.getCode() == null || reference.getCode().isBlank()) {
                continue;
            }
            if (officialInputs.isEmpty()) {
                anchored.add(reference);
                continue;
            }
            if (judgeEngine.judge(javaLanguage, reference.getCode(), officialInputs).verdict() == Verdict.AC) {
                anchored.add(reference);
            }
        }
        return anchored;
    }

    private AuditPlan.JudgeCaseChange toChange(List<ReferenceSolution> anchored, JudgeCase judgeCase) {
        List<ConsensusDecision.ReferenceRun> runs = new ArrayList<>();
        if (anchored.size() >= 2) {
            for (ReferenceSolution reference : anchored) {
                RunReport run = judgeEngine.run(javaLanguage, reference.getCode(), judgeCase.getInputText());
                runs.add(run.verdict() == Verdict.AC
                        ? ConsensusDecision.ReferenceRun.ok(OutputNormalizer.normalize(run.stdout()))
                        : ConsensusDecision.ReferenceRun.failed());
            }
        }
        ConsensusDecision decision = ConsensusDecision.of(anchored.size(), runs);
        return new AuditPlan.JudgeCaseChange(
                judgeCase.getId(),
                judgeCase.getEnabled(),
                decision.enabled(),
                judgeCase.getConfidence(),
                decision.confidence(),
                judgeCase.getExpectedOutput(),
                decision.expectedOutput(),
                decision.reason());
    }

    private List<JudgeCase> casesWithSource(Long questionId, String source) {
        return judgeCaseMapper.selectList(new QueryWrapper<JudgeCase>()
                .eq("question_id", questionId)
                .eq("source", source)
                .orderByAsc("id"));
    }

    private List<JudgeCase> enabledCasesWithSource(Long questionId, String source) {
        return judgeCaseMapper.selectList(new QueryWrapper<JudgeCase>()
                .eq("question_id", questionId)
                .eq("source", source)
                .eq("enabled", 1)
                .orderByAsc("id"));
    }

    private List<CaseInput> inputsOf(List<JudgeCase> cases) {
        return cases.stream()
                .map(judgeCase -> new CaseInput(judgeCase.getInputText(), judgeCase.getExpectedOutput()))
                .toList();
    }
}
