package com.codedojo.question.browse.api;

import com.codedojo.auth.model.UserRole;

import com.codedojo.auth.persistence.AppUserMapper;
import com.codedojo.auth.model.entity.AppUser;
import com.codedojo.security.JwtUtil;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * BUG-005：旧的同步判题入口 /api/judge 无参数校验、无限流、占用 Web 线程，
 * 且前端从未调用过（已由 /run 与 /submit 覆盖），因此该接口应当下线。
 */
@SpringBootTest
@AutoConfigureMockMvc
class LegacyJudgeEndpointTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private JwtUtil jwtUtil;
    @Autowired
    private AppUserMapper appUserMapper;

    private Long userId;
    private String token;

    @BeforeEach
    void setUp() {
        AppUser user = new AppUser();
        user.setUsername("legacy_user");
        user.setPasswordHash("x");
        user.setRole(UserRole.USER.value());
        appUserMapper.insert(user);
        userId = user.getId();
        token = jwtUtil.generate(userId, user.getUsername(), UserRole.USER);
    }

    @AfterEach
    void cleanup() {
        appUserMapper.deleteById(userId);
    }

    @Test
    void legacySyncEndpointIsGone() throws Exception {
        mockMvc.perform(post("/api/judge")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"questionSlug\":\"whatever\",\"code\":\"\",\"language\":\"Java\"}"))
                .andExpect(status().isNotFound());
    }
}
