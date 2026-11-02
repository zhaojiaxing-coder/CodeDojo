package com.codedojo.question.judgecase.domain;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 「共识自省」的纯判定：一条 AI 用例该被授信还是判为可疑，只取决于参考解在它上面的表现。
 *
 * <p>判定不碰数据库、不启动进程。调用方负责把每条参考解跑一遍并归一化输出，
 * 本类只做「锚定是否够、是否有解跑挂、输出是否唯一」这三件事。
 *
 * <p>{@code confidence} 为 {@code null} 表示「置信度保持不变」——参考解不足时
 * 这条用例会被停用，但它此前是不是 consensus 并没有被新的证据推翻。
 */
public record ConsensusDecision(String confidence, int enabled, String expectedOutput, String reason) {

    /** 参考解不足（< 2），无法形成共识。 */
    public static ConsensusDecision insufficientReferences(int anchoredCount) {
        return new ConsensusDecision(null, 0, null,
                "锚定参考解不足（" + anchoredCount + " < 2），该题 AI 用例全部置为不可判题");
    }

    /** 参考解在某条用例上跑挂（RE/TLE/CE）或输出不一致，判为可疑。 */
    public static ConsensusDecision suspect(String reason) {
        return new ConsensusDecision(CaseConfidence.SUSPECT, 0, null, reason);
    }

    /** 所有锚定参考解输出一致，写入期望输出并启用。 */
    public static ConsensusDecision consensus(String normalizedOutput) {
        return new ConsensusDecision(CaseConfidence.CONSENSUS, 1, normalizedOutput,
                "全部锚定参考解输出一致");
    }

    /** 一条参考解在某条候选输入上的运行结果。 */
    public record ReferenceRun(boolean ok, String normalizedOutput) {
        public static ReferenceRun failed() {
            return new ReferenceRun(false, null);
        }

        public static ReferenceRun ok(String normalizedOutput) {
            return new ReferenceRun(true, normalizedOutput);
        }
    }

    /**
     * 折叠判定：参考解不足 → 停用；有解跑挂 → 可疑；输出多于一种 → 可疑；否则 → 共识。
     * 宁可少不能多：任何一处不确定都落回 suspect。
     */
    public static ConsensusDecision of(int anchoredCount, List<ReferenceRun> runs) {
        if (anchoredCount < 2) {
            return insufficientReferences(anchoredCount);
        }
        if (runs == null || runs.size() != anchoredCount) {
            return suspect("参考解运行结果缺失（期望 " + anchoredCount + " 条，实际 "
                    + (runs == null ? 0 : runs.size()) + " 条）");
        }
        Set<String> outputs = new LinkedHashSet<>();
        for (ReferenceRun run : runs) {
            if (run == null || !run.ok()) {
                return suspect("存在未能跑通该输入的参考解，无法形成共识");
            }
            outputs.add(run.normalizedOutput());
        }
        if (outputs.size() != 1) {
            return suspect("参考解输出不一致（" + outputs.size() + " 种），无法形成共识");
        }
        return consensus(outputs.iterator().next());
    }
}
