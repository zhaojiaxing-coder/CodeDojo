package com.codedojo.security;

import com.codedojo.auth.model.UserRole;
import com.codedojo.auth.persistence.AppUserMapper;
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
                    UserRole role = effectiveRole(jwtUtil.parseRole(claims), userId);
                    if (role != null) {
                        LoginUser loginUser = new LoginUser(userId, username, role);
                        var auth = new UsernamePasswordAuthenticationToken(
                                loginUser, null,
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
     * 切到 deploy profile 的部署，别人都能自造一个 {@code role=ADMIN} 的 token 走通管理接口；
     * 把管理员降权或删号之后，旧 token 在一整天内照样好使。所以自称 ADMIN 时必须回查
     * {@code app_user.role}：库里不是 ADMIN 就降级，库里没这个人就不再是已登录状态。
     *
     * <p>USER 声明不回查——那是每一次请求的热路径，而它拿不到任何管理员能力。
     * 代价是「库里把人升为 ADMIN」需要等 token 刷新后才生效，方向上是安全的（延迟给权）。
     *
     * @return 生效角色；null 表示该 token 不再对应任何可用身份
     */
    private UserRole effectiveRole(UserRole claimedRole, Long userId) {
        if (claimedRole != UserRole.ADMIN) {
            return claimedRole;
        }
        AppUser stored = appUserMapper.selectById(userId);
        if (stored == null) {
            return null;
        }
        return UserRole.from(stored.getRole());
    }
}
