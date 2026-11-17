package com.codedojo.auth;

import com.codedojo.auth.model.UserStatus;
import com.codedojo.auth.mapper.AppUserMapper;
import com.codedojo.security.AuthenticatedPrincipal;
import com.codedojo.security.JwtUtil;
import com.codedojo.security.UserRole;
import com.codedojo.auth.model.entity.AppUser;
import io.jsonwebtoken.Claims;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;

@Component
public class JwtAuthFilter extends OncePerRequestFilter {

    private final JwtUtil jwtUtil;
    private final AppUserMapper appUserMapper;

    public JwtAuthFilter(JwtUtil jwtUtil, AppUserMapper appUserMapper) {
        this.jwtUtil = jwtUtil;
        this.appUserMapper = appUserMapper;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        String header = request.getHeader("Authorization");
        if (header != null && header.startsWith("Bearer ")) {
            String token = header.substring(7);
            try {
                Claims claims = jwtUtil.parse(token);
                String username = claims.getSubject();
                Long userId = jwtUtil.parseUserId(claims);
                if (username != null && userId != null) {
                    UserRole role = effectiveRole(userId);
                    if (role != null) {
                        AuthenticatedPrincipal authenticatedPrincipal = new AuthenticatedPrincipal(userId, username, role);
                        var auth = new UsernamePasswordAuthenticationToken(
                                authenticatedPrincipal, null,
                                List.of(new SimpleGrantedAuthority(role.authority())));
                        auth.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
                        SecurityContextHolder.getContext().setAuthentication(auth);
                    }
                }
            } catch (Exception e) {
                SecurityContextHolder.clearContext();
            }
        }
        filterChain.doFilter(request, response);
    }

    /**
     * 权限只认库里的角色，不认 token 里写了什么。
     *
     * <p>token 是自签式的：application-local.yaml 那把开发密钥就提交在仓库里，任何忘了
     * 切到 deploy profile 的部署，别人都能自造一个 {@code role=ADMIN} 的 token 走通管理接口。
     * 所以角色只认库内值，token 里的 role 仅作为兼容旧格式的载荷存在。
     *
     * <p>每次请求都回查用户状态：删号或停用必须立即让旧 token 失效，不能等 24 小时过期。
     * 这是每请求一次主键查询的代价，换取账号撤销的确定性。
     *
     * @return 生效角色；null 表示该 token 不再对应任何可用身份
     */
    private UserRole effectiveRole(Long userId) {
        AppUser stored = appUserMapper.selectById(userId);
        if (stored == null || UserStatus.from(stored.getStatus()) != UserStatus.ACTIVE) {
            return null;
        }
        return UserRole.from(stored.getRole());
    }
}
