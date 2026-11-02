package com.codedojo.question.integration;

import com.codedojo.auth.model.UserRole;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.codedojo.auth.persistence.AppUserMapper;
import com.codedojo.question.persistence.FavoriteMapper;
import com.codedojo.question.persistence.QuestionMapper;
import com.codedojo.question.persistence.UserQuestionProgressMapper;
import com.codedojo.question.persistence.QuestionTagMapper;
import com.codedojo.question.persistence.SubmissionMapper;
import com.codedojo.question.persistence.SubmissionResultMapper;
import com.codedojo.question.persistence.TagMapper;
import com.codedojo.question.persistence.JudgeCaseMapper;
import com.codedojo.question.persistence.ReferenceSolutionMapper;
import com.codedojo.auth.model.entity.AppUser;
import com.codedojo.question.model.entity.Favorite;
import com.codedojo.question.model.entity.Question;
import com.codedojo.question.model.entity.UserQuestionProgress;
import com.codedojo.question.model.entity.QuestionTag;
import com.codedojo.question.submission.model.entity.Submission;
import com.codedojo.question.submission.model.entity.SubmissionResult;
import com.codedojo.question.model.entity.Tag;
import com.codedojo.question.model.entity.JudgeCase;
import com.codedojo.question.model.entity.ReferenceSolution;
import com.codedojo.security.JwtUtil;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class ApiFlowTest {

    private static final String SLUG = "api-flow-test";
    private static final String AC_CODE = """
            import java.util.*;
            public class Main {
                public static void main(String[] args) {
                    Scanner sc = new Scanner(System.in);
                    int a = sc.nextInt(), b = sc.nextInt();
                    System.out.println(a + b);
                }
            }
            """;

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ReferenceSolutionMapper referenceSolutionMapper;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private JwtUtil jwtUtil;
    @Autowired
    private AppUserMapper appUserMapper;
    @Autowired
    private QuestionMapper questionMapper;
    @Autowired
    private JudgeCaseMapper judgeCaseMapper;
    @Autowired
    private TagMapper tagMapper;
    @Autowired
    private QuestionTagMapper questionTagMapper;
    @Autowired
    private FavoriteMapper favoriteMapper;
    @Autowired
    private UserQuestionProgressMapper userQuestionProgressMapper;
    @Autowired
    private SubmissionMapper submissionMapper;
    @Autowired
    private SubmissionResultMapper submissionResultMapper;

    private Long userId;
    private Long questionId;
    private Long tagId;
    private String token;

    @BeforeEach
    void setUp() {
        AppUser user = new AppUser();
        user.setUsername("flow_user");
        user.setPasswordHash("x");
        user.setRole(UserRole.ADMIN.value());
        appUserMapper.insert(user);
        userId = user.getId();
        token = jwtUtil.generate(userId, user.getUsername());

        Tag tag = new Tag();
        tag.setName("数组");
        tag.setSlug("array");
        tagMapper.insert(tag);
        tagId = tag.getId();

        Question question = new Question();
        question.setSlug(SLUG);
        question.setTitle("API Flow Test");
        question.setDifficulty(1);
        question.setFrequency(10);
        question.setContentHtml("<p>content</p>");
        question.setInputFormat("input");
        question.setOutputFormat("output");
        question.setMainTemplate(AC_CODE);
        question.setConvertStatus("ok");
        questionMapper.insert(question);
        questionId = question.getId();

        QuestionTag questionTag = new QuestionTag();
        questionTag.setQuestionId(questionId);
        questionTag.setTagId(tagId);
        questionTagMapper.insert(questionTag);

        JudgeCase judgeCase = new JudgeCase();
        judgeCase.setQuestionId(questionId);
        judgeCase.setInputText("1 2");
        judgeCase.setExpectedOutput("3");
        judgeCase.setSource("official");
        judgeCase.setConfidence("official");
        judgeCase.setEnabled(1);
        judgeCaseMapper.insert(judgeCase);

        // re-audit 的转换状态判定只认参考解（起步模板不再参与），所以要验「apply 会不会写」
        // 就必须真的放两条能通过官方用例的参考解
        for (int i = 0; i < 2; i++) {
            ReferenceSolution reference = new ReferenceSolution();
            reference.setQuestionId(questionId);
            reference.setKind("test");
            reference.setCode(AC_CODE);
            referenceSolutionMapper.insert(reference);
        }
    }

    @AfterEach
    void cleanup() {
        if (questionId != null) {
            judgeCaseMapper.delete(new QueryWrapper<JudgeCase>().eq("question_id", questionId));
            referenceSolutionMapper.delete(new QueryWrapper<ReferenceSolution>().eq("question_id", questionId));
            questionTagMapper.delete(new QueryWrapper<QuestionTag>().eq("question_id", questionId));
            favoriteMapper.delete(new QueryWrapper<Favorite>().eq("question_id", questionId));
            userQuestionProgressMapper.delete(new QueryWrapper<UserQuestionProgress>().eq("question_id", questionId));
            submissionIds().forEach(id -> submissionResultMapper.delete(
                    new QueryWrapper<SubmissionResult>().eq("submission_id", id)));
            submissionMapper.delete(new QueryWrapper<Submission>().eq("question_id", questionId));
            questionMapper.deleteById(questionId);
        }
        if (tagId != null) {
            tagMapper.deleteById(tagId);
        }
        if (userId != null) {
            appUserMapper.deleteById(userId);
        }
    }

    private java.util.List<Long> submissionIds() {
        return submissionMapper.selectList(new QueryWrapper<Submission>().eq("question_id", questionId))
                .stream().map(Submission::getId).toList();
    }

    @Test
    void listQuestionsReturnsWithTags() throws Exception {
        mockMvc.perform(get("/api/questions").param("search", "API Flow").header("Authorization", bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.records[0].slug").value(SLUG))
                .andExpect(jsonPath("$.data.records[0].tags[0]").value("数组"))
                .andExpect(jsonPath("$.data.records[0].status").value("todo"))
                .andExpect(jsonPath("$.data.records[0].favorite").value(false));
    }

    @Test
    void detailReturnsFields() throws Exception {
        mockMvc.perform(get("/api/questions/" + SLUG).header("Authorization", bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.slug").value(SLUG))
                .andExpect(jsonPath("$.data.mainTemplate").isNotEmpty())
                .andExpect(jsonPath("$.data.tags[0]").value("数组"))
                .andExpect(jsonPath("$.data.status").value("todo"));
    }

    @Test
    void listTags() throws Exception {
        mockMvc.perform(get("/api/tags").header("Authorization", bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[?(@.slug == 'array')]").exists());
    }

    @Test
    void favoriteToggleThenList() throws Exception {
        mockMvc.perform(post("/api/favorites/" + questionId).header("Authorization", bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").value(true));

        mockMvc.perform(get("/api/favorites").header("Authorization", bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].slug").value(SLUG));

        // 再切一次 → 取消收藏
        mockMvc.perform(post("/api/favorites/" + questionId).header("Authorization", bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").value(false));
    }

    /**
     * 收藏页的列集和题库页是同一套，状态与标签必须同源。
     *
     * <p>这里先给该用户造一条 tried 记录再查收藏页：硬编码 status="todo"、tags=[] 的实现
     * 会在这里当场露馅（同一道题在题库页「尝试过」、在收藏页「未做」）。
     */
    @Test
    void favoriteListReportsTheRealStatusAndTags() throws Exception {
        mockMvc.perform(post("/api/favorites/" + questionId).header("Authorization", bearer()))
                .andExpect(status().isOk());

        UserQuestionProgress userQuestionProgress = new UserQuestionProgress();
        userQuestionProgress.setUserId(userId);
        userQuestionProgress.setQuestionId(questionId);
        userQuestionProgress.setStatus("tried");
        userQuestionProgressMapper.insert(userQuestionProgress);

        mockMvc.perform(get("/api/favorites").header("Authorization", bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].questionId").value(questionId))
                .andExpect(jsonPath("$.data[0].status").value("tried"))
                .andExpect(jsonPath("$.data[0].tags[0]").value("数组"));
    }

    @Test
    void addAndListJudgeCases() throws Exception {
        mockMvc.perform(post("/api/questions/" + SLUG + "/judge-cases")
                        .header("Authorization", bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "inputText", "5 6", "expectedOutput", "11"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.source").value("manual"));

        mockMvc.perform(get("/api/questions/" + SLUG + "/judge-cases").header("Authorization", bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(2));
    }

    @Test
    void reAuditReturnsOk() throws Exception {
        // 默认 dry-run：只报告「会发生什么」，一列都不写
        mockMvc.perform(post("/api/questions/" + SLUG + "/re-audit").header("Authorization", bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.dryRun").value(true))
                .andExpect(jsonPath("$.data.convertOk").value(true))
                .andExpect(jsonPath("$.data.projectedConvertStatus").value("ok"));

        assertThat(questionMapper.selectById(questionId).getConvertStatus()).isEqualTo("ok");
    }

    @Test
    void reAuditApplyWritesOnlyWhenExplicitlyRequested() throws Exception {
        mockMvc.perform(post("/api/questions/" + SLUG + "/re-audit")
                        .param("dryRun", "false")
                        .header("Authorization", bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.dryRun").value(false))
                .andExpect(jsonPath("$.data.projectedConvertStatus").value("ok"));

        assertThat(questionMapper.selectById(questionId).getConvertStatus()).isEqualTo("ok");
    }

    @Test
    void reAuditRejectedForNonAdmin() throws Exception {
        AppUser normal = new AppUser();
        normal.setUsername("flow_user_normal");
        normal.setPasswordHash("x");
        normal.setRole(UserRole.USER.value());
        appUserMapper.insert(normal);
        String userToken = jwtUtil.generate(normal.getId(), normal.getUsername());
        try {
            mockMvc.perform(post("/api/questions/" + SLUG + "/re-audit")
                            .header("Authorization", "Bearer " + userToken))
                    .andExpect(status().isForbidden());
        } finally {
            appUserMapper.deleteById(normal.getId());
        }
    }

    @Test
    void manualCaseStartsPendingAndApprovalEnablesIt() throws Exception {
        // 任意登录用户提交用例 → 默认 pending、不参与正式判题
        mockMvc.perform(post("/api/questions/" + SLUG + "/judge-cases")
                        .header("Authorization", bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "inputText", "7 8", "expectedOutput", "15"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.source").value("manual"))
                .andExpect(jsonPath("$.data.confidence").value("pending"))
                .andExpect(jsonPath("$.data.enabled").value(0));

        Long caseId = judgeCaseMapper.selectList(
                        new QueryWrapper<JudgeCase>().eq("question_id", questionId))
                .stream().filter(judgeCase -> "manual".equals(judgeCase.getSource())).findFirst().orElseThrow().getId();

        // 管理员审核通过 → 参与正式判题
        mockMvc.perform(post("/api/judge-cases/" + caseId + "/approve")
                        .header("Authorization", bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.confidence").value("approved"))
                .andExpect(jsonPath("$.data.enabled").value(1));

        // 普通用户无权审核
        AppUser normal = new AppUser();
        normal.setUsername("flow_user_normal2");
        normal.setPasswordHash("x");
        normal.setRole(UserRole.USER.value());
        appUserMapper.insert(normal);
        try {
            mockMvc.perform(post("/api/judge-cases/" + caseId + "/approve")
                            .header("Authorization",
                                    "Bearer " + jwtUtil.generate(normal.getId(), normal.getUsername())))
                    .andExpect(status().isForbidden());
        } finally {
            appUserMapper.deleteById(normal.getId());
        }
    }

    private String bearer() {
        return "Bearer " + token;
    }
}
