package com.codedojo.security;

import com.codedojo.auth.model.UserRole;
import com.codedojo.auth.model.UserStatus;
import com.codedojo.auth.persistence.AppUserMapper;
import com.codedojo.auth.model.entity.AppUser;
import io.jsonwebtoken.Claims;
import jakarta.servlet.ServletException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import java.io.IOException;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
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

    private void presentToken() throws ServletException, IOException {
        Claims claims = mock(Claims.class);
        when(claims.getSubject()).thenReturn("alice");
        when(jwtUtil.parse("tok")).thenReturn(claims);
        when(jwtUtil.parseUserId(claims)).thenReturn(7L);

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Authorization", "Bearer tok");
        filter.doFilter(request, new MockHttpServletResponse(), (servletRequest, servletResponse) -> {
        });
    }

    /** 当前 Authentication 上的权限串，即 {@code hasRole(...)} 实际匹配的东西。 */
    private List<String> authorities() {
        return SecurityContextHolder.getContext().getAuthentication().getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .toList();
    }

    @Test
    @DisplayName("权限只由库里的角色决定")
    void databaseRoleDeterminesAuthority() throws Exception {
        AppUser stored = new AppUser();
        stored.setId(7L);
        stored.setRole(UserRole.USER.value());
        stored.setStatus(UserStatus.ACTIVE.value());
        when(appUserMapper.selectById(7L)).thenReturn(stored);

        presentToken();

        AuthenticatedPrincipal principal = SecurityUtil.currentUser();
        assertThat(principal).isNotNull();
        assertThat(principal.isAdmin())
                .as("提权必须被库里的真实角色否掉").isFalse();
        // 管理端点现在靠 @PreAuthorize("hasRole('ADMIN')") 把关，它读的是这条权限，
        // 所以这里断言的是「提权连权限都没拿到」——比断言某个方法会抛异常更贴近真正的执行路径
        assertThat(authorities()).containsExactly("ROLE_USER");
    }

    @Test
    @DisplayName("库里确实是 ADMIN → 权限照常生效（收紧不能把真管理员一起挡掉）")
    void adminClaimHoldsWhenDatabaseAgrees() throws Exception {
        AppUser stored = new AppUser();
        stored.setId(7L);
        stored.setRole(UserRole.ADMIN.value());
        stored.setStatus(UserStatus.ACTIVE.value());
        when(appUserMapper.selectById(7L)).thenReturn(stored);

        presentToken();

        assertThat(SecurityUtil.currentUser().isAdmin()).isTrue();
        assertThat(authorities()).containsExactly("ROLE_ADMIN");
    }

    @Test
    @DisplayName("库里已无此人（删号）→ 旧 token 不再等于已登录")
    void deletedUserTokenIsNotAuthenticated() throws Exception {
        when(appUserMapper.selectById(7L)).thenReturn(null);

        presentToken();

        assertThat(SecurityUtil.currentUser())
                .as("账号已不存在，旧 token 不该还能使").isNull();
    }

    @Test
    @DisplayName("普通 USER 也回查库，账号存在且 ACTIVE 才登录")
    void activeUserTokenIsAuthenticated() throws Exception {
        AppUser stored = new AppUser();
        stored.setId(7L);
        stored.setRole(UserRole.USER.value());
        stored.setStatus(UserStatus.ACTIVE.value());
        when(appUserMapper.selectById(7L)).thenReturn(stored);

        presentToken();

        AuthenticatedPrincipal principal = SecurityUtil.currentUser();
        assertThat(principal).isNotNull();
        assertThat(principal.getRole()).isEqualTo(UserRole.USER);
        assertThat(SecurityUtil.currentUserId()).isEqualTo(7L);
    }

    @Test
    @DisplayName("账号已停用 → 旧 token 立即失效")
    void disabledUserTokenIsRejected() throws Exception {
        AppUser stored = new AppUser();
        stored.setId(7L);
        stored.setRole(UserRole.USER.value());
        stored.setStatus(UserStatus.DISABLED.value());
        when(appUserMapper.selectById(7L)).thenReturn(stored);

        presentToken();

        assertThat(SecurityUtil.currentUser()).isNull();
    }

    @Test
    @DisplayName("未知账号状态按不可用处理，不能静默放行")
    void unknownUserStatusIsRejected() throws Exception {
        AppUser stored = new AppUser();
        stored.setId(7L);
        stored.setRole(UserRole.USER.value());
        stored.setStatus("LOCKED");
        when(appUserMapper.selectById(7L)).thenReturn(stored);

        presentToken();

        assertThat(SecurityUtil.currentUser()).isNull();
    }
}
