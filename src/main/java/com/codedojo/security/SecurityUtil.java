package com.codedojo.security;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

/** 从 SecurityContext 取当前登录用户 id 的便捷工具。 */
public final class SecurityUtil {
    private SecurityUtil() {
    }

    public static Long currentUserId() {
        LoginUser u = currentUser();
        return u == null ? null : u.getId();
    }

    public static LoginUser currentUser() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof LoginUser u) {
            return u;
        }
        return null;
    }

    /** 当前用户必须是 ADMIN，否则抛 FORBIDDEN。 */
    public static void requireAdmin() {
        LoginUser u = currentUser();
        if (u == null || !u.isAdmin()) {
            throw new com.codedojo.common.BizException(
                    com.codedojo.common.ErrorCode.FORBIDDEN, "需要管理员权限");
        }
    }
}
