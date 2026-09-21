package com.codedojo.judgecase;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.codedojo.mapper.AppUserMapper;
import com.codedojo.mapper.JudgeCaseMapper;
import com.codedojo.mapper.QuestionMapper;
import com.codedojo.mapper.ReferenceSolutionMapper;
import com.codedojo.model.dto.plan.ReAuditResult;
import com.codedojo.model.entity.auth.AppUser;
import com.codedojo.model.entity.question.JudgeCase;
import com.codedojo.model.entity.question.Question;
import com.codedojo.model.entity.question.ReferenceSolution;
import com.codedojo.security.JwtUtil;
import com.codedojo.service.question.JudgeCaseService;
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
        Question q = newQuestion(SUM_AC, "ok");
        insertOfficial(q.getId(), "1 2", "3");
        insertAi(q.getId(), "2 3", "5", CaseConfidence.CONSENSUS, 1);
        insertAi(q.getId(), "4 5", "999", CaseConfidence.CONSENSUS, 1);
        insertRef(q.getId(), SUM_AC);
        insertRef(q.getId(), SUM_AC);

        String beforeQuestion = q.getConvertStatus();
        String beforeCases = casesSnapshot(q.getId());

        ReAuditResult result = judgeCaseService.reAudit(q.getSlug(), true);

        assertThat(result.isDryRun()).isTrue();
        assertThat(questionMapper.selectById(q.getId()).getConvertStatus()).isEqualTo(beforeQuestion);
        assertThat(casesSnapshot(q.getId())).isEqualTo(beforeCases);
    }

    @Test
    @DisplayName("dry-run 的投影与随后真跑的结果逐字段一致（dry-run 不是第二个真相源）")
    void projectionEqualsAppliedResult() {
        Question q = newQuestion(SUM_AC, "ok");
        insertOfficial(q.getId(), "1 2", "3");
        insertAi(q.getId(), "2 3", "5", CaseConfidence.CONSENSUS, 1);
        insertAi(q.getId(), "4 5", "999", CaseConfidence.SUSPECT, 0);
        insertRef(q.getId(), SUM_AC);
        insertRef(q.getId(), SUM_AC);

        ReAuditResult plan = judgeCaseService.reAudit(q.getSlug(), true);
        String beforeApply = casesSnapshot(q.getId());

        judgeCaseService.reAudit(q.getSlug(), false);

        assertThat(questionMapper.selectById(q.getId()).getConvertStatus())
                .isEqualTo(plan.getProjectedConvertStatus());
        // 真跑之后的状态就是 dry-run 报出来的目标状态
        for (ReAuditResult.ChangeVO change : plan.getChanges()) {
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
        assertThat(casesSnapshot(q.getId())).isNotEqualTo(beforeApply);
    }

    @Test
    @DisplayName("参考解一致 → 授信 consensus 并写入参考解产出的期望输出")
    void agreeingReferencesGrantConsensusAndRewriteExpected() {
        Question q = newQuestion(SUM_AC, "ok");
        insertOfficial(q.getId(), "1 2", "3");
        Long ai = insertAi(q.getId(), "4 5", "999", CaseConfidence.SUSPECT, 0);
        insertRef(q.getId(), SUM_AC);
        insertRef(q.getId(), SUM_AC);

        ReAuditResult plan = judgeCaseService.reAudit(q.getSlug(), true);
        assertThat(plan.getAnchoredReferences()).isEqualTo(2);
        assertThat(plan.getCasesToEnable()).isEqualTo(1);
        assertThat(plan.getExpectedOutputRewrites()).isEqualTo(1);
        assertThat(plan.getChanges()).singleElement()
                .satisfies(c -> assertThat(c.getToExpectedOutput()).isEqualTo("9"));

        judgeCaseService.reAudit(q.getSlug(), false);
        JudgeCase after = judgeCaseMapper.selectById(ai);
        assertThat(after.getEnabled()).isEqualTo(1);
        assertThat(after.getConfidence()).isEqualTo(CaseConfidence.CONSENSUS);
        assertThat(after.getExpectedOutput()).isEqualTo("9");
    }

    @Test
    @DisplayName("两条参考解都通过官方用例、但在别处输出不一致 → suspect 且停用")
    void disagreeingReferencesMakeCaseSuspect() {
        Question q = newQuestion(SUM_AC, "ok");
        insertOfficial(q.getId(), "1 2", "3");
        Long ai = insertAi(q.getId(), "4 5", "9", CaseConfidence.CONSENSUS, 1);
        insertRef(q.getId(), SUM_AC);
        insertRef(q.getId(), SUM_SNEAKY); // 官方用例全过，但在 4 5 上输出 0

        ReAuditResult plan = judgeCaseService.reAudit(q.getSlug(), true);

        assertThat(plan.getAnchoredReferences()).isEqualTo(2);
        assertThat(plan.getCasesToDisable()).isEqualTo(1);
        assertThat(plan.getProjectedConvertStatus()).isEqualTo(ReplayDecision.CONVERT_OK);

        judgeCaseService.reAudit(q.getSlug(), false);
        JudgeCase after = judgeCaseMapper.selectById(ai);
        assertThat(after.getEnabled()).isZero();
        assertThat(after.getConfidence()).isEqualTo(CaseConfidence.SUSPECT);
    }

    @Test
    @DisplayName("只有 1 条参考解能锚定 → AI 用例停用，但置信度不被改写")
    void insufficientAnchoringDisablesWithoutRewritingConfidence() {
        Question q = newQuestion(SUM_AC, "ok");
        insertOfficial(q.getId(), "1 2", "3");
        Long ai = insertAi(q.getId(), "4 5", "9", CaseConfidence.CONSENSUS, 1);
        insertRef(q.getId(), SUM_AC);
        insertRef(q.getId(), SUM_WRONG); // 通不过官方用例 → 不被锚定

        ReAuditResult plan = judgeCaseService.reAudit(q.getSlug(), true);

        assertThat(plan.getAnchoredReferences()).isEqualTo(1);
        assertThat(plan.getBlockedReasons()).anySatisfy(r -> assertThat(r).contains("锚定参考解"));
        assertThat(plan.getCasesToDisable()).isEqualTo(1);

        judgeCaseService.reAudit(q.getSlug(), false);
        JudgeCase after = judgeCaseMapper.selectById(ai);
        assertThat(after.getEnabled()).isZero();
        assertThat(after.getConfidence()).isEqualTo(CaseConfidence.CONSENSUS);
    }

    @Test
    @DisplayName("没有参考解 → AI 用例停用，但置信度不被改写（不伪造 suspect 证据）")
    void noReferencesDisablesWithoutRewritingConfidence() {
        Question q = newQuestion(SUM_AC, "ok");
        insertOfficial(q.getId(), "1 2", "3");
        Long ai = insertAi(q.getId(), "4 5", "9", CaseConfidence.CONSENSUS, 1);

        judgeCaseService.reAudit(q.getSlug(), false);

        JudgeCase after = judgeCaseMapper.selectById(ai);
        assertThat(after.getEnabled()).isZero();
        assertThat(after.getConfidence()).isEqualTo(CaseConfidence.CONSENSUS);
        assertThat(after.getExpectedOutput()).isEqualTo("9");
    }

    @Test
    @DisplayName("起步模板不参与判定：模板是错代码，只要参考解齐了仍判 ok")
    void brokenTemplateDoesNotDecideConvertStatus() {
        Question q = newQuestion(SUM_WRONG, "ok");
        insertOfficial(q.getId(), "1 2", "3");
        insertRef(q.getId(), SUM_AC);
        insertRef(q.getId(), SUM_AC);

        ReAuditResult plan = judgeCaseService.reAudit(q.getSlug(), true);

        assertThat(plan.isConvertOk()).isTrue();
        assertThat(plan.getProjectedConvertStatus()).isEqualTo(ReplayDecision.CONVERT_OK);
    }

    @Test
    @DisplayName("一条参考解都没有 → 不写 convert_status：起步模板再烂也不能把题锁死")
    void noReferenceSolutionsLeavesConvertStatusUntouched() {
        // 起步模板是一段错代码、官方用例也在，但没有任何参考解可用作判定依据
        Question q = newQuestion(SUM_WRONG, "ok");
        insertOfficial(q.getId(), "1 2", "3");

        ReAuditResult plan = judgeCaseService.reAudit(q.getSlug(), true);

        assertThat(plan.getProjectedConvertStatus())
                .as("没有参考解就没有判定依据，不得写 convert_status").isNull();
        assertThat(plan.isConvertOk()).isFalse();
        assertThat(plan.getConvertReason()).contains("参考解");
    }

    @Test
    @DisplayName("题目没有官方用例 → 不写 convert_status（既不判通过，也不锁死）")
    void noOfficialCasesLeavesConvertStatusUntouched() {
        Question q = newQuestion(SUM_AC, "pending");
        insertAi(q.getId(), "4 5", "9", CaseConfidence.PENDING, 0);

        ReAuditResult plan = judgeCaseService.reAudit(q.getSlug(), true);
        assertThat(plan.getProjectedConvertStatus()).isNull();
        assertThat(plan.getBlockedReasons()).anySatisfy(r -> assertThat(r).contains("没有官方用例"));

        judgeCaseService.reAudit(q.getSlug(), false);
        assertThat(questionMapper.selectById(q.getId()).getConvertStatus()).isEqualTo("pending");
    }

    @Test
    @DisplayName("HTTP 端点默认就是 dry-run：不传参数不会改动任何数据")
    void endpointDefaultsToDryRun() throws Exception {
        Question q = newQuestion(SUM_AC, "ok");
        insertOfficial(q.getId(), "1 2", "3");
        insertAi(q.getId(), "4 5", "999", CaseConfidence.CONSENSUS, 1);
        insertRef(q.getId(), SUM_AC);
        insertRef(q.getId(), SUM_AC);

        String beforeCases = casesSnapshot(q.getId());
        String token = adminToken();

        mockMvc.perform(post("/api/questions/" + q.getSlug() + "/re-audit")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.dryRun").value(true))
                .andExpect(jsonPath("$.data.projectedConvertStatus").value(ReplayDecision.CONVERT_OK))
                .andExpect(jsonPath("$.data.changes.length()").value(1));

        assertThat(casesSnapshot(q.getId())).isEqualTo(beforeCases);
        assertThat(questionMapper.selectById(q.getId()).getConvertStatus()).isEqualTo("ok");
    }

    // ---------------------------------------------------------------- 夹具

    private Question newQuestion(String template, String convertStatus) {
        Question q = new Question();
        q.setSlug("reaudit-" + UUID.randomUUID());
        q.setTitle("re-audit dry-run test");
        q.setDifficulty(1);
        q.setFrequency(0);
        q.setContentHtml("<p>content</p>");
        q.setMainTemplate(template);
        q.setConvertStatus(convertStatus);
        questionMapper.insert(q);
        questionId = q.getId();
        return q;
    }

    private void insertOfficial(Long qid, String input, String expected) {
        insertCase(qid, input, expected, CaseSource.OFFICIAL, CaseConfidence.OFFICIAL, 1);
    }

    private Long insertAi(Long qid, String input, String expected, String confidence, int enabled) {
        return insertCase(qid, input, expected, CaseSource.AI, confidence, enabled);
    }

    private Long insertCase(Long qid, String input, String expected, String source, String confidence, int enabled) {
        JudgeCase c = new JudgeCase();
        c.setQuestionId(qid);
        c.setInputText(input);
        c.setExpectedOutput(expected);
        c.setSource(source);
        c.setConfidence(confidence);
        c.setEnabled(enabled);
        judgeCaseMapper.insert(c);
        return c.getId();
    }

    private void insertRef(Long qid, String code) {
        ReferenceSolution ref = new ReferenceSolution();
        ref.setQuestionId(qid);
        ref.setKind("test");
        ref.setCode(code);
        referenceSolutionMapper.insert(ref);
    }

    private String casesSnapshot(Long qid) {
        List<String> rows = new ArrayList<>();
        for (JudgeCase c : judgeCaseMapper.selectList(new QueryWrapper<JudgeCase>()
                .eq("question_id", qid).orderByAsc("id"))) {
            rows.add(c.getId() + ":" + c.getSource() + ":" + c.getEnabled() + ":"
                    + c.getConfidence() + ":" + c.getExpectedOutput());
        }
        return String.join("|", rows);
    }

    private String adminToken() {
        AppUser u = new AppUser();
        u.setUsername("reaudit_admin_" + UUID.randomUUID());
        u.setPasswordHash("x");
        u.setRole("ADMIN");
        appUserMapper.insert(u);
        userId = u.getId();
        return jwtUtil.generate(u.getId(), u.getUsername(), "ADMIN");
    }
}
