package com.codedojo.question.submission.integration;

import com.codedojo.auth.model.UserRole;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.codedojo.question.submission.worker.JudgeTaskProcessor;
import com.codedojo.question.model.enums.SubmissionStatus;
import com.codedojo.auth.persistence.AppUserMapper;
import com.codedojo.question.persistence.JudgeCaseMapper;
import com.codedojo.question.persistence.QuestionMapper;
import com.codedojo.question.persistence.UserQuestionProgressMapper;
import com.codedojo.question.persistence.SubmissionMapper;
import com.codedojo.question.persistence.SubmissionResultMapper;
import com.codedojo.auth.model.entity.AppUser;
import com.codedojo.question.submission.model.entity.Submission;
import com.codedojo.question.submission.model.entity.SubmissionResult;
import com.codedojo.question.model.entity.JudgeCase;
import com.codedojo.question.model.entity.Question;
import com.codedojo.question.model.entity.UserQuestionProgress;
import com.codedojo.security.JwtUtil;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.fail;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 提交判题链路的端到端特征测试：HTTP 提交 → 异步判题 → 轮询 → 结果与题目状态。
 *
 * <p>存在的意义是给 Phase 2（判题可信链重构）当安全网。Phase 2 要动三处语义：
 * <ol>
 *   <li>{@code submission.status}/{@code verdict} 拆成三列（生命周期 / 代码结果 / 平台侧原因）；</li>
 *   <li>结果与用例的对应关系从「按下标对齐」改成按 {@code judgeCaseId} 对齐；</li>
 *   <li>{@code passedCount}/{@code totalCount} 的单一真相源。</li>
 * </ol>
 * 所以这里把**现状**逐条钉死（包括当前已知的别扭之处，例如提前退出时落库的
 * {@code total_count} 与接口返回的 {@code totalCount} 不是同一个数）——
 * 改语义时必须显式改这些断言，而不能悄悄漂移。
 */
@SpringBootTest
@AutoConfigureMockMvc
class SubmitEndToEndTest {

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

    /** 1+2 能过（输出 3），5+7 会输出 0 → 第二个用例失败。 */
    private static final String SUM_FIRST_CASE_ONLY = """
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
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private JwtUtil jwtUtil;
    @Autowired
    private JudgeTaskProcessor judgeTaskProcessor;
    @Autowired
    private AppUserMapper appUserMapper;
    @Autowired
    private QuestionMapper questionMapper;
    @Autowired
    private JudgeCaseMapper judgeCaseMapper;
    @Autowired
    private UserQuestionProgressMapper userQuestionProgressMapper;
    @Autowired
    private SubmissionMapper submissionMapper;
    @Autowired
    private SubmissionResultMapper submissionResultMapper;

    private Long userId;
    private Long questionId;

    @AfterEach
    void cleanup() {
        if (questionId != null) {
            List<Long> submissionIds = submissionMapper.selectList(new QueryWrapper<Submission>()
                            .eq("question_id", questionId))
                    .stream().map(Submission::getId).toList();
            for (Long id : submissionIds) {
                submissionResultMapper.delete(new QueryWrapper<SubmissionResult>().eq("submission_id", id));
            }
            submissionMapper.delete(new QueryWrapper<Submission>().eq("question_id", questionId));
            judgeCaseMapper.delete(new QueryWrapper<JudgeCase>().eq("question_id", questionId));
            if (userId != null) {
                userQuestionProgressMapper.delete(new QueryWrapper<UserQuestionProgress>()
                        .eq("question_id", questionId).eq("user_id", userId));
            }
            questionMapper.deleteById(questionId);
            questionId = null;
        }
        if (userId != null) {
            appUserMapper.deleteById(userId);
            userId = null;
        }
    }

    @Test
    @DisplayName("全部用例通过：verdict=AC、逐用例明细与用例一一对应、题目状态变 solved")
    void acceptedSubmissionRecordsEveryCaseInOrder() throws Exception {
        Question question = newQuestion();
        insertCase(question.getId(), "1 2", "3");
        insertCase(question.getId(), "5 7", "12");
        String token = userToken();

        Long id = submit(question.getSlug(), SUM_AC, token);
        JsonNode detail = pollUntilDone(id, token);

        assertThat(detail.get("status").asText()).isEqualTo("done");
        assertThat(detail.get("verdict").asText()).isEqualTo("AC");
        assertThat(detail.get("passedCount").asInt()).isEqualTo(2);
        assertThat(detail.get("totalCount").asInt()).isEqualTo(2);

        // 明细与用例按下标一一对应：第 i 条明细必须挂第 i 个用例的输入/期望
        JsonNode results = detail.get("results");
        assertThat(results).hasSize(2);
        assertThat(results.get(0).get("input").asText()).isEqualTo("1 2");
        assertThat(results.get(0).get("expected").asText()).isEqualTo("3");
        assertThat(results.get(1).get("input").asText()).isEqualTo("5 7");
        assertThat(results.get(1).get("expected").asText()).isEqualTo("12");

        assertThat(questionStatusOf(question.getId())).isEqualTo("solved");
    }

    @Test
    @DisplayName("中途失败：verdict=WA、只记录执行过的用例、题目状态变 tried")
    void wrongAnswerStopsAtFirstFailureAndRecordsTheRightCase() throws Exception {
        Question question = newQuestion();
        insertCase(question.getId(), "1 2", "3");
        insertCase(question.getId(), "5 7", "12");
        insertCase(question.getId(), "9 9", "18");
        String token = userToken();

        Long id = submit(question.getSlug(), SUM_FIRST_CASE_ONLY, token);
        JsonNode detail = pollUntilDone(id, token);

        assertThat(detail.get("verdict").asText()).isEqualTo("WA");
        JsonNode results = detail.get("results");
        assertThat(results).as("首个非 AC 即提前返回，只落前两条明细").hasSize(2);
        assertThat(results.get(1).get("input").asText())
                .as("失败明细必须挂在真正失败的那条用例上（第二个）")
                .isEqualTo("5 7");
        assertThat(results.get(1).get("expected").asText()).isEqualTo("12");
        assertThat(results.get(1).get("verdict").asText()).isEqualTo("WA");

        // 单一真相源：接口返回的 passed/total 必须就是落库的那两个值
        assertThat(detail.get("passedCount").asInt()).isEqualTo(1);
        assertThat(detail.get("totalCount").asInt()).isEqualTo(3);
        assertThat(detail.get("totalCount").asInt())
                .as("接口返回的 totalCount 必须等于落库值（此前是拿明细行数重算的）")
                .isEqualTo(storedTotalCount(id));
        assertThat(detail.get("passedCount").asInt())
                .isEqualTo(storedPassedCount(id));

        assertThat(questionStatusOf(question.getId())).isEqualTo("tried");
    }

    @Test
    @DisplayName("solved 不回退：拿到 AC 之后再次提交失败，状态仍是 solved，只推进最近一次提交")
    void solvedDoesNotRegressWhenALaterSubmissionFails() throws Exception {
        Question question = newQuestion();
        insertCase(question.getId(), "5 7", "12");
        String token = userToken();

        Long first = submit(question.getSlug(), SUM_AC, token);
        assertThat(pollUntilDone(first, token).get("verdict").asText()).isEqualTo("AC");
        assertThat(questionStatusOf(question.getId())).isEqualTo("solved");

        Long second = submit(question.getSlug(), SUM_FIRST_CASE_ONLY, token);
        assertThat(pollUntilDone(second, token).get("verdict").asText()).isEqualTo("WA");

        UserQuestionProgress after = questionStatusRow(question.getId());
        assertThat(after.getStatus())
                .as("solved 一旦达成不回退（这条规则现在写在 UPDATE 的 SQL 条件里，"
                        + "不再依赖「先读一遍再决定」的旧值）")
                .isEqualTo("solved");
        assertThat(after.getLastSubmissionId())
                .as("状态不回退，但最近一次提交仍要推进")
                .isEqualTo(second);
    }

    @Test
    @DisplayName("平台侧原因（无可信用例）不落成用户结果：failureReason 独立记录且题目状态不被改成 tried")
    void platformSideFailureDoesNotTouchQuestionStatus() {
        Question question = newQuestion();
        Submission submission = new Submission();
        submission.setUserId(newUser());
        submission.setQuestionId(question.getId());
        submission.setCode(SUM_AC);
        submission.setLanguage("Java");
        submission.setStatus(SubmissionStatus.QUEUED.value);
        submissionMapper.insert(submission);

        judgeTaskProcessor.process(submission.getId());

        Submission after = submissionMapper.selectById(submission.getId());
        assertThat(after.getStatus()).isEqualTo(SubmissionStatus.DONE.value);
        assertThat(after.getVerdict())
                .as("平台侧失败时 verdict 必须为空：verdict 只装用户代码的结果")
                .isNull();
        assertThat(after.getFailureReason())
                .as("平台侧原因走独立列")
                .isEqualTo("NO_TEST_CASE");
        assertThat(questionStatusOf(question.getId()))
                .as("没有跑过用户代码，就不该产生「尝试过」的记录")
                .isNull();
    }

    @Test
    @DisplayName("重复派发只判一次：第二次 process 不会重复写明细")
    void duplicateDispatchIsIdempotent() {
        Question question = newQuestion();
        insertCase(question.getId(), "1 2", "3");
        Submission submission = new Submission();
        submission.setUserId(newUser());
        submission.setQuestionId(question.getId());
        submission.setCode(SUM_AC);
        submission.setLanguage("Java");
        submission.setStatus(SubmissionStatus.QUEUED.value);
        submissionMapper.insert(submission);

        judgeTaskProcessor.process(submission.getId());
        judgeTaskProcessor.process(submission.getId());

        List<SubmissionResult> results = submissionResultMapper.selectList(
                new QueryWrapper<SubmissionResult>().eq("submission_id", submission.getId()));
        assertThat(results).hasSize(1);
        assertThat(submissionMapper.selectById(submission.getId()).getVerdict()).isEqualTo("AC");
    }

    // ------------------------------------------------------------------ 工具

    private Question newQuestion() {
        Question question = new Question();
        question.setSlug("e2e-" + UUID.randomUUID());
        question.setTitle("端到端判题测试");
        question.setDifficulty(1);
        question.setFrequency(0);
        question.setConvertStatus("ok");
        question.setMainTemplate(SUM_AC);
        questionMapper.insert(question);
        questionId = question.getId();
        return question;
    }

    private void insertCase(Long questionId, String input, String expected) {
        JudgeCase judgeCase = new JudgeCase();
        judgeCase.setQuestionId(questionId);
        judgeCase.setInputText(input);
        judgeCase.setExpectedOutput(expected);
        judgeCase.setSource("official");
        judgeCase.setConfidence("official");
        judgeCase.setEnabled(1);
        judgeCaseMapper.insert(judgeCase);
    }

    private Long newUser() {
        AppUser user = new AppUser();
        user.setUsername("e2e_" + UUID.randomUUID());
        user.setPasswordHash("x");
        user.setRole(UserRole.USER.value());
        appUserMapper.insert(user);
        userId = user.getId();
        return user.getId();
    }

    private String userToken() {
        Long id = newUser();
        return jwtUtil.generate(id, "e2e_user");
    }

    private Long submit(String slug, String code, String token) throws Exception {
        MvcResult mvcResult = mockMvc.perform(post("/api/questions/" + slug + "/submit")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("code", code, "language", "Java"))))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode body = objectMapper.readTree(mvcResult.getResponse().getContentAsString());
        return body.get("data").asLong();
    }

    private JsonNode pollUntilDone(Long submissionId, String token) throws Exception {
        long deadline = System.currentTimeMillis() + 60_000;
        List<String> seen = new ArrayList<>();
        while (System.currentTimeMillis() < deadline) {
            MvcResult mvcResult = mockMvc.perform(get("/api/submissions/" + submissionId)
                            .header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk())
                    .andReturn();
            JsonNode body = objectMapper.readTree(mvcResult.getResponse().getContentAsString());
            JsonNode data = body.get("data");
            String state = data.get("status").asText() + "/" + data.get("verdict");
            if (seen.isEmpty() || !seen.get(seen.size() - 1).equals(state)) {
                seen.add(state);
            }
            if ("done".equals(data.get("status").asText())) {
                return data;
            }
            Thread.sleep(100);
        }
        fail("提交在 60s 内没有到达 done 状态，观察到：" + seen);
        return null;
    }

    private Integer storedTotalCount(Long submissionId) {
        return submissionMapper.selectById(submissionId).getTotalCount();
    }

    private Integer storedPassedCount(Long submissionId) {
        return submissionMapper.selectById(submissionId).getPassedCount();
    }

    private String questionStatusOf(Long questionId) {
        UserQuestionProgress userQuestionProgress = questionStatusRow(questionId);
        return userQuestionProgress == null ? null : userQuestionProgress.getStatus();
    }

    private UserQuestionProgress questionStatusRow(Long questionId) {
        return userQuestionProgressMapper.selectOne(new QueryWrapper<UserQuestionProgress>()
                .eq("user_id", userId).eq("question_id", questionId));
    }
}
