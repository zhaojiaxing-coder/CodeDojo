package com.codedojo.question.judgecase.integration;

import com.codedojo.security.UserRole;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.codedojo.common.BizException;
import com.codedojo.auth.mapper.AppUserMapper;
import com.codedojo.question.mapper.JudgeCaseMapper;
import com.codedojo.question.mapper.QuestionMapper;
import com.codedojo.question.mapper.ReferenceSolutionMapper;
import com.codedojo.question.judgecase.domain.CaseConfidence;
import com.codedojo.question.judgecase.domain.CaseSource;
import com.codedojo.question.judgecase.domain.ReplayDecision;
import com.codedojo.question.judgecase.model.dto.ReAuditVO;
import com.codedojo.auth.model.entity.AppUser;
import com.codedojo.question.model.entity.JudgeCase;
import com.codedojo.question.model.entity.Question;
import com.codedojo.question.model.entity.ReferenceSolution;
import com.codedojo.security.JwtUtil;
import com.codedojo.question.judgecase.application.JudgeCaseService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * re-audit 的「先算后写」语义。
 *
 * <p>改造前：{@code POST /re-audit} 会不可逆地改写题库——把起步骨架当参考解跑官方用例，
 * 于是带官方示例的题目被批量翻成「待修复」（此后拒绝一切提交），同时把该题 AI 用例整批停用。
 * 现在默认 dry-run，且 dry-run 与真跑共用同一份计划。
 *
 * <p>本测试同时接管原先 {@code ReplayValidatorTest} 与 {@code ConsensusAuditor*(Test|UnitTest)}
 * 覆盖的不变量（回放通过/失败、共识一致/不一致、参考解不足时的停用语义）。
 *
 * <p>夹具约定：所有 {@code main_template} 都是不解题的起步骨架（{@link #STARTER}），
 * 参考解才写成完整解。这样「起步模板是否被当成 oracle」就不再是一个假设，而是被
 * {@link #starterTemplateIsNotAnOracle()} 直接证明的事实。
 */
@SpringBootTest
@AutoConfigureMockMvc
class ReAuditDryRunTest {

    private static final String SUM_AC = """
            import java.util.*;
            public class Main {
                public static void main(String[] args) {
                    Scanner sc = new Scanner(System.in);
                    int a = sc.nextInt(), b = sc.nextInt();
                    System.out.println(a + b);
                }
            }
            """;

    /**
     * 真实起步骨架：读得进输入，但**不解题**（打印一行空）。
     *
     * <p>每个夹具的 {@code main_template} 都是它，这是刻意的。此前夹具把起步模板写成一段
     * 完整 AC 解，于是「拿起步模板当 oracle」这个错误实现也能全绿——模板恰好能过官方用例。
     * 换成骨架之后，任何重新引入该实现的改动都会当场露馅：模板跑不过官方用例，会被判成
     * 「待修复」，而判题拒绝非 ok 的题目，一次真 apply 就锁题。
     */
    private static final String STARTER = """
            import java.util.*;
            public class Main {
                public static void main(String[] args) {
                    Scanner sc = new Scanner(System.in);
                    // TODO: 读输入、打印输出
                    System.out.println();
                }
            }
            """;

    /** 读入两个数但不输出正确结果：能编译、能跑，但对官方用例是 WA。 */
    private static final String SUM_WRONG = """
            import java.util.*;
            public class Main {
                public static void main(String[] args) {
                    Scanner sc = new Scanner(System.in);
                    int a = sc.nextInt(), b = sc.nextInt();
                    System.out.println(0);
                }
            }
            """;

    /**
     * 恰好能通过官方用例（1 2 → 3）、但在其他输入上给出错误结果。
     * 这正是共识审计要抓的东西：只靠官方示例锚定是不够的。
     */
    private static final String SUM_SNEAKY = """
            import java.util.*;
            public class Main {
                public static void main(String[] args) {
                    Scanner sc = new Scanner(System.in);
                    int a = sc.nextInt(), b = sc.nextInt();
                    System.out.println(a + b == 3 ? 3 : 0);
                }
            }
            """;

    @Autowired
    private JudgeCaseService judgeCaseService;
    @Autowired
    private QuestionMapper questionMapper;
    @Autowired
    private JudgeCaseMapper judgeCaseMapper;
    @Autowired
    private ReferenceSolutionMapper referenceSolutionMapper;
    @Autowired
    private AppUserMapper appUserMapper;
    @Autowired
    private JwtUtil jwtUtil;
    @Autowired
    private MockMvc mockMvc;

    private Long questionId;
    private Long userId;

    @AfterEach
    void cleanup() {
        if (questionId != null) {
            judgeCaseMapper.delete(new QueryWrapper<JudgeCase>().eq("question_id", questionId));
            referenceSolutionMapper.delete(new QueryWrapper<ReferenceSolution>().eq("question_id", questionId));
            questionMapper.deleteById(questionId);
            questionId = null;
        }
        if (userId != null) {
            appUserMapper.deleteById(userId);
            userId = null;
        }
    }

    @Test
    @DisplayName("dry-run 一列都不写：题目状态与每条用例的 enabled/confidence/expected 全部保持不变")
    void dryRunWritesNothing() {
        Question question = newQuestion(STARTER, "ok");
        insertOfficial(question.getId(), "1 2", "3");
        insertAi(question.getId(), "2 3", "5", CaseConfidence.CONSENSUS, 1);
        insertAi(question.getId(), "4 5", "999", CaseConfidence.CONSENSUS, 1);
        insertRef(question.getId(), SUM_AC);
        insertRef(question.getId(), SUM_AC);

        String beforeQuestion = question.getConvertStatus();
        String beforeCases = casesSnapshot(question.getId());

        ReAuditVO result = judgeCaseService.reAudit(question.getSlug(), true);

        assertThat(result.isDryRun()).isTrue();
        assertThat(questionMapper.selectById(question.getId()).getConvertStatus()).isEqualTo(beforeQuestion);
        assertThat(casesSnapshot(question.getId())).isEqualTo(beforeCases);
    }

    @Test
    @DisplayName("dry-run 的投影与随后真跑的结果逐字段一致（dry-run 不是第二个真相源）")
    void planEqualsAppliedResult() {
        Question question = newQuestion(STARTER, "ok");
        insertOfficial(question.getId(), "1 2", "3");
        insertAi(question.getId(), "2 3", "5", CaseConfidence.CONSENSUS, 1);
        insertAi(question.getId(), "4 5", "999", CaseConfidence.SUSPECT, 0);
        insertRef(question.getId(), SUM_AC);
        insertRef(question.getId(), SUM_AC);

        ReAuditVO plan = judgeCaseService.reAudit(question.getSlug(), true);
        String beforeApply = casesSnapshot(question.getId());

        judgeCaseService.reAudit(question.getSlug(), false);

        assertThat(questionMapper.selectById(question.getId()).getConvertStatus())
                .isEqualTo(plan.getTargetConvertStatus());
        // 真跑之后的状态就是 dry-run 报出来的目标状态
        for (ReAuditVO.JudgeCaseChangeVO change : plan.getChanges()) {
            JudgeCase after = judgeCaseMapper.selectById(change.getCaseId());
            assertThat(after.getEnabled()).as("case %d enabled", change.getCaseId())
                    .isEqualTo(change.getToEnabled());
            if (change.getToConfidence() != null) {
                assertThat(after.getConfidence()).isEqualTo(change.getToConfidence());
            }
            if (change.getToExpectedOutput() != null) {
                assertThat(after.getExpectedOutput()).isEqualTo(change.getToExpectedOutput());
            }
        }
        assertThat(casesSnapshot(question.getId())).isNotEqualTo(beforeApply);
    }

    @Test
    @DisplayName("参考解一致 → 授信 consensus 并写入参考解产出的期望输出")
    void agreeingReferencesGrantConsensusAndRewriteExpected() {
        Question question = newQuestion(STARTER, "ok");
        insertOfficial(question.getId(), "1 2", "3");
        Long aiCaseId = insertAi(question.getId(), "4 5", "999", CaseConfidence.SUSPECT, 0);
        insertRef(question.getId(), SUM_AC);
        insertRef(question.getId(), SUM_AC);

        ReAuditVO plan = judgeCaseService.reAudit(question.getSlug(), true);
        assertThat(plan.getAnchoredReferences()).isEqualTo(2);
        assertThat(plan.getCasesToEnable()).isEqualTo(1);
        assertThat(plan.getExpectedOutputRewrites()).isEqualTo(1);
        assertThat(plan.getChanges()).singleElement()
                .satisfies(change -> assertThat(change.getToExpectedOutput()).isEqualTo("9"));

        judgeCaseService.reAudit(question.getSlug(), false);
        JudgeCase after = judgeCaseMapper.selectById(aiCaseId);
        assertThat(after.getEnabled()).isEqualTo(1);
        assertThat(after.getConfidence()).isEqualTo(CaseConfidence.CONSENSUS);
        assertThat(after.getExpectedOutput()).isEqualTo("9");
    }

    @Test
    @DisplayName("两条参考解都通过官方用例、但在别处输出不一致 → suspect 且停用")
    void disagreeingReferencesMakeCaseSuspect() {
        Question question = newQuestion(STARTER, "ok");
        insertOfficial(question.getId(), "1 2", "3");
        Long aiCaseId = insertAi(question.getId(), "4 5", "9", CaseConfidence.CONSENSUS, 1);
        insertRef(question.getId(), SUM_AC);
        insertRef(question.getId(), SUM_SNEAKY); // 官方用例全过，但在 4 5 上输出 0

        ReAuditVO plan = judgeCaseService.reAudit(question.getSlug(), true);

        assertThat(plan.getAnchoredReferences()).isEqualTo(2);
        assertThat(plan.getCasesToDisable()).isEqualTo(1);
        assertThat(plan.getTargetConvertStatus()).isEqualTo(ReplayDecision.CONVERT_OK);

        judgeCaseService.reAudit(question.getSlug(), false);
        JudgeCase after = judgeCaseMapper.selectById(aiCaseId);
        assertThat(after.getEnabled()).isZero();
        assertThat(after.getConfidence()).isEqualTo(CaseConfidence.SUSPECT);
    }

    @Test
    @DisplayName("只有 1 条参考解能锚定 → 非 dry-run 被拒绝，AI 用例保持启用（dry-run 仍可预演）")
    void insufficientAnchoringRejectsApplyAndKeepsCases() {
        Question question = newQuestion(STARTER, "ok");
        insertOfficial(question.getId(), "1 2", "3");
        Long aiCaseId = insertAi(question.getId(), "4 5", "9", CaseConfidence.CONSENSUS, 1);
        insertRef(question.getId(), SUM_AC);
        insertRef(question.getId(), SUM_WRONG); // 通不过官方用例 → 不被锚定

        ReAuditVO plan = judgeCaseService.reAudit(question.getSlug(), true);

        assertThat(plan.getAnchoredReferences()).isEqualTo(1);
        assertThat(plan.getBlockedReasons()).anySatisfy(blockedReason -> assertThat(blockedReason).contains("锚定参考解"));
        assertThat(plan.getCasesToDisable()).isEqualTo(1);
        assertOnlyDisablesWithoutNewEvidence(plan);

        assertThatThrownBy(() -> judgeCaseService.reAudit(question.getSlug(), false))
                .isInstanceOf(BizException.class);
        JudgeCase after = judgeCaseMapper.selectById(aiCaseId);
        assertThat(after.getEnabled()).isEqualTo(1);
        assertThat(after.getConfidence()).isEqualTo(CaseConfidence.CONSENSUS);
    }

    @Test
    @DisplayName("没有参考解 → 非 dry-run 被拒绝，AI 用例与题目状态保持原样")
    void noReferencesRejectsApplyAndKeepsCases() {
        Question question = newQuestion(STARTER, "ok");
        insertOfficial(question.getId(), "1 2", "3");
        Long aiCaseId = insertAi(question.getId(), "4 5", "9", CaseConfidence.CONSENSUS, 1);

        ReAuditVO plan = judgeCaseService.reAudit(question.getSlug(), true);
        assertThat(plan.getAnchoredReferences()).isZero();
        assertOnlyDisablesWithoutNewEvidence(plan);

        assertThatThrownBy(() -> judgeCaseService.reAudit(question.getSlug(), false))
                .isInstanceOf(BizException.class);

        JudgeCase after = judgeCaseMapper.selectById(aiCaseId);
        assertThat(after.getEnabled()).isEqualTo(1);
        assertThat(after.getConfidence()).isEqualTo(CaseConfidence.CONSENSUS);
        assertThat(after.getExpectedOutput()).isEqualTo("9");
        assertThat(questionMapper.selectById(question.getId()).getConvertStatus())
                .as("没有参考解就没有判定依据，convert_status 必须原样不动")
                .isEqualTo("ok");
    }

    /**
     * 夹具自检：起步骨架**真的**不是 oracle。
     *
     * <p>没有这条，整套夹具的可信度只建立在「骨架恰好跑不过」的假设上：万一骨架能过官方用例，
     * 下面所有「参考解不足」的场景都会变成「锚定充足」，而测试依然绿——
     * 那正是这份夹具此前的问题（起步模板写成完整 AC 解，错误实现照样全绿）。
     */
    @Test
    @DisplayName("起步骨架当参考解锚定不上：证明夹具里的模板确实不是可用 oracle")
    void starterTemplateIsNotAnOracle() {
        Question question = newQuestion(STARTER, "ok");
        insertOfficial(question.getId(), "1 2", "3");
        insertAi(question.getId(), "4 5", "9", CaseConfidence.CONSENSUS, 1);
        insertRef(question.getId(), STARTER);
        insertRef(question.getId(), STARTER);
        insertRef(question.getId(), SUM_AC); // 唯一一条真解

        ReAuditVO plan = judgeCaseService.reAudit(question.getSlug(), true);

        assertThat(plan.getAnchoredReferences())
                .as("两条骨架都跑不过官方用例，只有真解能锚定")
                .isEqualTo(1);
        assertOnlyDisablesWithoutNewEvidence(plan);
    }

    /**
     * 锚定不足时的契约：**只允许往停用方向变**。
     *
     * <p>参考解不够时并不存在「这条用例是错的」这个证据，所以不得伪造 suspect、不得改写期望
     * 输出；题目本身也不能被写成「待修复」——判题拒绝非 ok 的题，而 Java 侧没有编辑题目的
     * 端点，一次真 apply 就锁死。（「待修复」常量因此只用于识别存量数据。）
     */
    private void assertOnlyDisablesWithoutNewEvidence(ReAuditVO plan) {
        assertThat(plan.getTargetConvertStatus())
                .as("没有足够参考解就没有判定依据，convert_status 不得被改")
                .isNull();
        assertThat(plan.getExpectedOutputRewrites()).isZero();
        assertThat(plan.getChanges())
                .isNotEmpty()
                .allSatisfy(change -> {
                    assertThat(change.getFromEnabled()).isEqualTo(1);
                    assertThat(change.getToEnabled()).isZero();
                    assertThat(change.getToConfidence()).as("不得伪造 suspect 证据").isNull();
                    assertThat(change.getToExpectedOutput()).as("不得写期望输出").isNull();
                });
    }

    @Test
    @DisplayName("起步模板不参与判定：模板是错代码，只要参考解齐了仍判 ok")
    void brokenTemplateDoesNotDecideConvertStatus() {
        Question question = newQuestion(SUM_WRONG, "ok");
        insertOfficial(question.getId(), "1 2", "3");
        insertRef(question.getId(), SUM_AC);
        insertRef(question.getId(), SUM_AC);

        ReAuditVO plan = judgeCaseService.reAudit(question.getSlug(), true);

        assertThat(plan.isConvertOk()).isTrue();
        assertThat(plan.getTargetConvertStatus()).isEqualTo(ReplayDecision.CONVERT_OK);
    }

    @Test
    @DisplayName("一条参考解都没有 → 不写 convert_status：起步模板再烂也不能把题锁死")
    void noReferenceSolutionsLeavesConvertStatusUntouched() {
        // 起步模板是一段错代码、官方用例也在，但没有任何参考解可用作判定依据
        Question question = newQuestion(SUM_WRONG, "ok");
        insertOfficial(question.getId(), "1 2", "3");

        ReAuditVO plan = judgeCaseService.reAudit(question.getSlug(), true);

        assertThat(plan.getTargetConvertStatus())
                .as("没有参考解就没有判定依据，不得写 convert_status").isNull();
        assertThat(plan.isConvertOk()).isFalse();
        assertThat(plan.getConvertReason()).contains("参考解");
    }

    @Test
    @DisplayName("题目没有官方用例 → 不写 convert_status（既不判通过，也不锁死）")
    void noOfficialCasesLeavesConvertStatusUntouched() {
        Question question = newQuestion(SUM_AC, "pending");
        insertAi(question.getId(), "4 5", "9", CaseConfidence.PENDING, 0);

        ReAuditVO plan = judgeCaseService.reAudit(question.getSlug(), true);
        assertThat(plan.getTargetConvertStatus()).isNull();
        assertThat(plan.getBlockedReasons()).anySatisfy(blockedReason -> assertThat(blockedReason).contains("没有官方用例"));

        assertThatThrownBy(() -> judgeCaseService.reAudit(question.getSlug(), false))
                .isInstanceOf(BizException.class);
        assertThat(questionMapper.selectById(question.getId()).getConvertStatus()).isEqualTo("pending");
    }

    @Test
    @DisplayName("被停用的 official 用例不能成为回放 oracle")
    void disabledOfficialCaseIsNotUsedAsOracle() {
        Question question = newQuestion(SUM_AC, "pending");
        insertCase(question.getId(), "1 2", "3",
                CaseSource.OFFICIAL, CaseConfidence.OFFICIAL, 0);

        ReAuditVO plan = judgeCaseService.reAudit(question.getSlug(), true);

        assertThat(plan.getBlockedReasons())
                .anySatisfy(blockedReason -> assertThat(blockedReason).contains("没有官方用例"));
    }

    @Test
    @DisplayName("HTTP 端点默认就是 dry-run：不传参数不会改动任何数据")
    void endpointDefaultsToDryRun() throws Exception {
        Question question = newQuestion(STARTER, "ok");
        insertOfficial(question.getId(), "1 2", "3");
        insertAi(question.getId(), "4 5", "999", CaseConfidence.CONSENSUS, 1);
        insertRef(question.getId(), SUM_AC);
        insertRef(question.getId(), SUM_AC);

        String beforeCases = casesSnapshot(question.getId());
        String token = adminToken();

        mockMvc.perform(post("/api/questions/" + question.getSlug() + "/re-audit")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.dryRun").value(true))
                .andExpect(jsonPath("$.data.projectedConvertStatus").value(ReplayDecision.CONVERT_OK))
                .andExpect(jsonPath("$.data.changes.length()").value(1));

        assertThat(casesSnapshot(question.getId())).isEqualTo(beforeCases);
        assertThat(questionMapper.selectById(question.getId()).getConvertStatus()).isEqualTo("ok");
    }

    // ---------------------------------------------------------------- 夹具

    private Question newQuestion(String template, String convertStatus) {
        Question question = new Question();
        question.setSlug("reaudit-" + UUID.randomUUID());
        question.setTitle("re-audit dry-run test");
        question.setDifficulty(1);
        question.setFrequency(0);
        question.setContentHtml("<p>content</p>");
        question.setMainTemplate(template);
        question.setConvertStatus(convertStatus);
        questionMapper.insert(question);
        questionId = question.getId();
        return question;
    }

    private void insertOfficial(Long questionId, String input, String expected) {
        insertCase(questionId, input, expected, CaseSource.OFFICIAL, CaseConfidence.OFFICIAL, 1);
    }

    private Long insertAi(Long questionId, String input, String expected, String confidence, int enabled) {
        return insertCase(questionId, input, expected, CaseSource.AI, confidence, enabled);
    }

    private Long insertCase(Long questionId, String input, String expected, String source, String confidence, int enabled) {
        JudgeCase judgeCase = new JudgeCase();
        judgeCase.setQuestionId(questionId);
        judgeCase.setInputText(input);
        judgeCase.setExpectedOutput(expected);
        judgeCase.setSource(source);
        judgeCase.setConfidence(confidence);
        judgeCase.setEnabled(enabled);
        judgeCaseMapper.insert(judgeCase);
        return judgeCase.getId();
    }

    private void insertRef(Long questionId, String code) {
        ReferenceSolution reference = new ReferenceSolution();
        reference.setQuestionId(questionId);
        reference.setKind("test");
        reference.setCode(code);
        referenceSolutionMapper.insert(reference);
    }

    private String casesSnapshot(Long questionId) {
        List<String> rows = new ArrayList<>();
        for (JudgeCase judgeCase : judgeCaseMapper.selectList(new QueryWrapper<JudgeCase>()
                .eq("question_id", questionId).orderByAsc("id"))) {
            rows.add(judgeCase.getId() + ":" + judgeCase.getSource() + ":" + judgeCase.getEnabled() + ":"
                    + judgeCase.getConfidence() + ":" + judgeCase.getExpectedOutput());
        }
        return String.join("|", rows);
    }

    private String adminToken() {
        AppUser user = new AppUser();
        user.setUsername("reaudit_admin_" + UUID.randomUUID());
        user.setPasswordHash("x");
        user.setRole(UserRole.ADMIN.value());
        appUserMapper.insert(user);
        userId = user.getId();
        return jwtUtil.generate(user.getId(), user.getUsername());
    }
}
