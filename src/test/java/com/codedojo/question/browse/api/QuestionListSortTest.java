package com.codedojo.question.browse.api;

import com.codedojo.auth.model.UserRole;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.codedojo.auth.persistence.AppUserMapper;
import com.codedojo.question.persistence.QuestionMapper;
import com.codedojo.auth.model.entity.AppUser;
import com.codedojo.question.model.entity.Question;
import com.codedojo.security.JwtUtil;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 题库列表的排序契约：{@code sort} 白名单 + {@code order} 方向。
 *
 * <p>用 {@code search} 把自己的 5 行圈出来断言**相对顺序**，因此不依赖库里本来有哪些题、
 * 也不受别的测试留下的数据影响。
 *
 * <p>夹具刻意埋了两个陷阱：
 * <ul>
 *   <li>两条 {@code frequency=750} 的题，**先插的那条题号更大**（912 先于 206 插）——
 *       这样并列时若按题号排就会得到相反的顺序，能真正验到「并列用 id 兜底」。</li>
 *   <li>难度排序的次关键字是频次降序，所以 {@code order=desc} 只翻难度、不翻频次。</li>
 * </ul>
 */
@SpringBootTest
@AutoConfigureMockMvc
class QuestionListSortTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private QuestionMapper questionMapper;
    @Autowired
    private AppUserMapper appUserMapper;
    @Autowired
    private JwtUtil jwtUtil;

    /** 每次跑都换一个，避免与上一次运行留下的行、或 @Cacheable 的旧 key 撞上 */
    private String probe;
    private Long userId;
    private String token;

    @BeforeEach
    void setUp() {
        probe = "sortprobe" + UUID.randomUUID().toString().replace("-", "").substring(0, 10);
        // 插入顺序 = id 顺序，刻意与题号顺序不一致
        insert(912, 2, 750);
        insert(206, 1, 750);
        insert(3, 2, 1189);
        insert(21, 1, 333);
        insert(25, 3, 528);

        AppUser user = new AppUser();
        user.setUsername("sort_user_" + probe);
        user.setPasswordHash("x");
        user.setRole(UserRole.USER.value());
        appUserMapper.insert(user);
        userId = user.getId();
        token = jwtUtil.generate(userId, user.getUsername(), UserRole.USER);
    }

    @AfterEach
    void tearDown() {
        questionMapper.delete(new QueryWrapper<Question>().like("title", probe));
        if (userId != null) {
            appUserMapper.deleteById(userId);
            userId = null;
        }
    }

    @Test
    @DisplayName("不传 sort/order → 频次降序（老行为不变），并列时按 id 而不是题号")
    void defaultsToFrequencyDescending() throws Exception {
        assertThat(order(null, null)).containsExactly("3", "912", "206", "25", "21");
    }

    @Test
    @DisplayName("sort=frequency&order=asc → 频次升序")
    void frequencyAscending() throws Exception {
        assertThat(order("frequency", "asc")).containsExactly("21", "25", "912", "206", "3");
    }

    @Test
    @DisplayName("sort=difficulty&order=asc → 难度升序，同难度内频次降序")
    void difficultyAscending() throws Exception {
        assertThat(order("difficulty", "asc")).containsExactly("206", "21", "3", "912", "25");
    }

    @Test
    @DisplayName("sort=difficulty&order=desc → 只翻难度，同难度内仍是频次降序")
    void difficultyDescendingKeepsFrequencyDescending() throws Exception {
        assertThat(order("difficulty", "desc")).containsExactly("25", "3", "912", "206", "21");
    }

    @Test
    @DisplayName("sort=frontendId 忽略 order：传 desc 也仍是题号升序（与上一题/下一题同序）")
    void frontendIdIgnoresOrder() throws Exception {
        assertThat(order("frontendId", "desc")).containsExactly("3", "21", "25", "206", "912");
        assertThat(order("frontendId", "asc")).containsExactly("3", "21", "25", "206", "912");
    }

    @Test
    @DisplayName("未知 sort 回落频次，方向仍按 order")
    void unknownSortFallsBackToFrequency() throws Exception {
        assertThat(order("nonsense", "asc"))
                .as("未知键回落成频次 + 请求给的方向")
                .containsExactly("21", "25", "912", "206", "3");
        assertThat(order("nonsense", null))
                .as("不传方向就是频次降序")
                .containsExactly("3", "912", "206", "25", "21");
    }

    // ---------------------------------------------------------------- 夹具

    private void insert(int frontendId, int difficulty, int frequency) {
        Question question = new Question();
        question.setSlug(probe + "-" + frontendId);
        question.setTitle(probe + " #" + frontendId);
        question.setFrontendId(String.valueOf(frontendId));
        question.setDifficulty(difficulty);
        question.setFrequency(frequency);
        question.setContentHtml("<p>sort probe</p>");
        question.setConvertStatus("ok");
        questionMapper.insert(question);
    }

    /** 请求一次列表，按返回顺序取出 frontendId。sort/order 传 null 表示不带这个参数。 */
    private List<String> order(String sort, String order) throws Exception {
        var request = get("/api/questions")
                .param("search", probe)
                .param("size", "50")
                .header("Authorization", "Bearer " + token);
        if (sort != null) {
            request = request.param("sort", sort);
        }
        if (order != null) {
            request = request.param("order", order);
        }
        String body = mockMvc.perform(request)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(5))
                .andReturn().getResponse().getContentAsString();

        List<String> frontendIds = new ArrayList<>();
        for (var node : objectMapper.readTree(body).get("data").get("records")) {
            frontendIds.add(node.get("frontendId").asText());
        }
        return frontendIds;
    }
}
