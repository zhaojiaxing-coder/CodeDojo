package com.codedojo.question.judgecase.api;

import com.codedojo.auth.model.UserRole;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.codedojo.auth.persistence.AppUserMapper;
import com.codedojo.question.persistence.JudgeCaseMapper;
import com.codedojo.question.persistence.QuestionMapper;
import com.codedojo.auth.model.entity.AppUser;
import com.codedojo.question.model.entity.JudgeCase;
import com.codedojo.question.model.entity.Question;
import com.codedojo.security.JwtUtil;
import com.codedojo.question.judgecase.application.JudgeCaseService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * BUG-002：普通用户不得拿到隐藏判题用例（consensus / 待审核）的输入与期望输出，
 * 否则可以针对隐藏数据写特判代码。
 */
@SpringBootTest
@AutoConfigureMockMvc
class JudgeCaseVisibilityTest {

    private static final String SLUG = "visibility-test";
    private static final String OFFICIAL_INPUT = "1 2";
    private static final String HIDDEN_INPUT = "99 100";
    private static final String PENDING_INPUT = "7 8";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private JwtUtil jwtUtil;
    @Autowired
    private AppUserMapper appUserMapper;
    @Autowired
    private QuestionMapper questionMapper;
    @Autowired
    private JudgeCaseMapper judgeCaseMapper;
    @Autowired
    private JudgeCaseService judgeCaseService;

    private Long questionId;
    private Long normalUserId;
    private Long adminUserId;
    private String normalToken;
    private String adminToken;

    @BeforeEach
    void setUp() {
        AppUser normal = new AppUser();
        normal.setUsername("visibility_user");
        normal.setPasswordHash("x");
        normal.setRole(UserRole.USER.value());
        appUserMapper.insert(normal);
        normalUserId = normal.getId();
        normalToken = jwtUtil.generate(normalUserId, normal.getUsername(), UserRole.USER);

        AppUser admin = new AppUser();
        admin.setUsername("visibility_admin");
        admin.setPasswordHash("x");
        admin.setRole(UserRole.ADMIN.value());
        appUserMapper.insert(admin);
        adminUserId = admin.getId();
        adminToken = jwtUtil.generate(adminUserId, admin.getUsername(), UserRole.ADMIN);

        Question question = new Question();
        question.setSlug(SLUG);
        question.setTitle("Visibility Test");
        question.setDifficulty(1);
        question.setContentHtml("<p>content</p>");
        question.setConvertStatus("ok");
        questionMapper.insert(question);
        questionId = question.getId();

        insertCase(OFFICIAL_INPUT, "3", "official", "official", 1);
        insertCase(HIDDEN_INPUT, "199", "ai", "consensus", 1);
        insertCase(PENDING_INPUT, "15", "manual", "pending", 0);
    }

    @AfterEach
    void cleanup() {
        judgeCaseMapper.delete(new QueryWrapper<JudgeCase>().eq("question_id", questionId));
        questionMapper.deleteById(questionId);
        appUserMapper.deleteById(normalUserId);
        appUserMapper.deleteById(adminUserId);
    }

    private void insertCase(String input, String expected, String source, String confidence, int enabled) {
        JudgeCase judgeCase = new JudgeCase();
        judgeCase.setQuestionId(questionId);
        judgeCase.setInputText(input);
        judgeCase.setExpectedOutput(expected);
        judgeCase.setSource(source);
        judgeCase.setConfidence(confidence);
        judgeCase.setEnabled(enabled);
        judgeCaseMapper.insert(judgeCase);
    }

    @Test
    void normalUserOnlySeesOfficialCases() throws Exception {
        String body = mockMvc.perform(get("/api/questions/" + SLUG + "/judge-cases")
                        .header("Authorization", "Bearer " + normalToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].inputText").value(OFFICIAL_INPUT))
                .andReturn().getResponse().getContentAsString();

        assertThat(body).doesNotContain(HIDDEN_INPUT).doesNotContain("199");
        assertThat(body).doesNotContain(PENDING_INPUT);
    }

    @Test
    void normalUserDoesNotReceiveAuditFields() throws Exception {
        String body = mockMvc.perform(get("/api/questions/" + SLUG + "/judge-cases")
                        .header("Authorization", "Bearer " + normalToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].confidence").doesNotExist())
                .andExpect(jsonPath("$.data[0].enabled").doesNotExist())
                .andReturn().getResponse().getContentAsString();

        assertThat(body).doesNotContain("consensus");
    }

    @Test
    void adminSeesEveryCaseWithAuditFields() throws Exception {
        mockMvc.perform(get("/api/questions/" + SLUG + "/judge-cases")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(3))
                .andExpect(jsonPath("$.data[0].confidence").value("official"))
                .andExpect(jsonPath("$.data[1].confidence").value("consensus"))
                .andExpect(jsonPath("$.data[1].enabled").value(1));
    }

    @Test
    void questionDetailExamplesOnlyExposeOfficialCases() throws Exception {
        String body = mockMvc.perform(get("/api/questions/" + SLUG)
                        .header("Authorization", "Bearer " + normalToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.examples.length()").value(1))
                .andExpect(jsonPath("$.data.examples[0].input").value(OFFICIAL_INPUT))
                .andReturn().getResponse().getContentAsString();

        assertThat(body).doesNotContain(HIDDEN_INPUT);
    }

    /** 判题仍然只能看可信用例全集：过滤逻辑只作用于读接口，不能误伤判题。 */
    @Test
    void judgingStillLoadsAllTrustedCases() {
        assertThat(judgeCaseMapper.selectList(JudgeCaseService.trustedCases(questionId)))
                .hasSize(2)
                .extracting(JudgeCase::getInputText)
                .containsExactlyInAnyOrder(OFFICIAL_INPUT, HIDDEN_INPUT);
    }

    /**
     * 被驳回的 official 不能再当「示例」下发。
     *
     * <p>展示口径（{@code publicCases}）一度漏了 {@code enabled=1}，而 runOfficial 与
     * {@code trustedCases} 都只看启用中的用例：管理员驳回一条 official 之后，它会继续出现在
     * 题目详情与用例列表里，判题却当它不存在——用户照着示例调，怎么调都过不了。
     */
    @Test
    void rejectedOfficialCaseIsNoLongerOfferedAsAnExample() throws Exception {
        JudgeCase official = judgeCaseMapper.selectOne(new QueryWrapper<JudgeCase>()
                .eq("question_id", questionId).eq("source", "official"));
        judgeCaseService.reject(official.getId());

        mockMvc.perform(get("/api/questions/" + SLUG + "/judge-cases")
                        .header("Authorization", "Bearer " + normalToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(0));

        // reject 会 evict 详情缓存，所以这一次读到的必然是新状态
        mockMvc.perform(get("/api/questions/" + SLUG).header("Authorization", "Bearer " + normalToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.examples.length()").value(0));

        // 三处口径一致：判题同样不认这条被驳回的 official
        assertThat(judgeCaseMapper.selectList(JudgeCaseService.trustedCases(questionId)))
                .extracting(JudgeCase::getInputText)
                .containsExactly(HIDDEN_INPUT);
    }
}
