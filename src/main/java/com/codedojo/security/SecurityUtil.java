package com.codedojo.security;

import com.codedojo.common.BizException;
import com.codedojo.common.ErrorCode;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * 当前用户与数据归属的唯一入口。
 *
 * <p>登录交给 SecurityConfig，角色用 {@code @PreAuthorize}；按 id 取单行后必须调
 * {@link #requireOwner}，列表/统计用 user_id 条件收窄。拒绝统一说“不存在”，不暴露资源是否存在。
 */
public final class SecurityUtil {
    private SecurityUtil() {
    }

    public static Long currentUserId() {
        AuthenticatedPrincipal user = currentUser();
        return user == null ? null : user.getId();
    }

    public static AuthenticatedPrincipal currentUser() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof AuthenticatedPrincipal authenticatedPrincipal) {
            return authenticatedPrincipal;
        }
        return null;
    }

    /** 当前用户是否是管理员（不抛异常，供「同一条数据按角色给不同字段」这类分支用）。 */
    public static boolean isAdmin() {
        AuthenticatedPrincipal user = currentUser();
        return user != null && user.isAdmin();
    }

    /**
     * 归属类接口的入口条件：必须有登录用户。
     *
     * <p>不能靠「userId 为空时用空条件查一遍」兜过去——那会让未登录请求拿到一份
     * 「什么都没有」的正常响应，与「你真的没有数据」无法区分。
     */
    public static void requireLogin(Long userId) {
        if (userId == null) {
            throw new BizException(ErrorCode.UNAUTHORIZED, "请先登录");
        }
    }

    /**
     * 单行资源的归属校验：{@code ownerId} 必须等于当前用户；
     * 资源不存在（{@code ownerId == null}）与不是自己的，回同一个错误。
     */
    public static void requireOwner(Long userId, Long ownerId, ErrorCode notFoundCode, String message) {
        requireLogin(userId);
        if (!userId.equals(ownerId)) {
            throw new BizException(notFoundCode, message);
        }
    }

    public static void requireOwner(Long userId, Long ownerId, ErrorCode notFoundCode) {
        requireOwner(userId, ownerId, notFoundCode, notFoundCode.message);
    }
}
