package com.codedojo.security;

import com.codedojo.common.BizException;
import com.codedojo.mapper.AppUserMapper;
import com.codedojo.model.entity.auth.AppUser;
import io.jsonwebtoken.Claims;
import jakarta.servlet.ServletException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;

import java.io.IOException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 管理员身份必须以库里的 role 为准，不能只看 token 里写了什么。
 *
 * <p>改造前 {@code JwtAuthFilter} 直接把 claim 里的 role 塞进权限：而
 * application-local.yaml 里那把明文开发密钥是提交进仓库的，任何没显式切到 deploy
 * profile 的部署，都能被外人自签一个 {@code role=ADMIN} 的 token 打通全部管理接口；
 * 库里把某人降权或删号之后，他手里的旧 token 在 24 小时内依旧有效。
 */
class JwtAuthFilterTest {

    private JwtUtil jwtUtil;
    private AppUserMapper appUserMapper;
    private JwtAuthFilter filter;

    @BeforeEach
    void setUp() {
        jwtUtil = mock(JwtUtil.class);
        appUserMapper = mock(AppUserMapper.class);
        filter = new JwtAuthFilter(jwtUtil, appUserMapper);
        SecurityContextHolder.clearContext();
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    private void presentToken(String claimedRole) throws ServletException, IOException {
        Claims claims = mock(Claims.class);
        when(claims.getSubject()).thenReturn("alice");
        when(jwtUtil.parse("tok")).thenReturn(claims);
        when(jwtUtil.parseUserId(claims)).thenReturn(7L);
        when(jwtUtil.parseRole(claims)).thenReturn(claimedRole);

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Authorization", "Bearer tok");
        filter.doFilter(request, new MockHttpServletResponse(), (rq, rs) -> {
        });
    }

    @Test
    @DisplayName("token 自称 ADMIN 但库里是 USER → 不得拿到管理员权限")
    void adminClaimIsDowngradedWhenDatabaseDisagrees() throws Exception {
        AppUser stored = new AppUser();
        stored.setId(7L);
        stored.setRole("USER");
        when(appUserMapper.selectById(7L)).thenReturn(stored);

        presentToken("ADMIN");

        LoginUser principal = SecurityUtil.currentUser();
        assertThat(principal).isNotNull();
        assertThat(principal.isAdmin())
                .as("提权必须被库里的真实角色否掉").isFalse();
        assertThatThrownBy(SecurityUtil::requireAdmin).isInstanceOf(BizException.class);
    }

    @Test
    @DisplayName("库里确实是 ADMIN → 权限照常生效（收紧不能把真管理员一起挡掉）")
    void adminClaimHoldsWhenDatabaseAgrees() throws Exception {
        AppUser stored = new AppUser();
        stored.setId(7L);
        stored.setRole("ADMIN");
        when(appUserMapper.selectById(7L)).thenReturn(stored);

        presentToken("ADMIN");

        assertThat(SecurityUtil.currentUser().isAdmin()).isTrue();
        SecurityUtil.requireAdmin();
    }

    @Test
    @DisplayName("库里已无此人（删号）→ 旧 token 不再等于已登录")
    void deletedUserTokenIsNotAuthenticated() throws Exception {
        when(appUserMapper.selectById(7L)).thenReturn(null);

        presentToken("ADMIN");

        assertThat(SecurityUtil.currentUser())
                .as("账号已不存在，旧 token 不该还能使").isNull();
    }

    @Test
    @DisplayName("普通 USER 不必回查库，仍然照常登录")
    void normalUserClaimNeedsNoLookup() throws Exception {
        presentToken("USER");

        LoginUser principal = SecurityUtil.currentUser();
        assertThat(principal).isNotNull();
        assertThat(principal.getRole()).isEqualTo("USER");
        assertThat(SecurityUtil.currentUserId()).isEqualTo(7L);
    }
}
