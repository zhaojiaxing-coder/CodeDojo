package com.codedojo.security;

import com.codedojo.common.BizException;
import com.codedojo.common.ErrorCode;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * 「当前是谁」与「这条数据是不是他的」的唯一入口。
 *
 * <p>授权分三层，各有一处落点（改代码前先读这段，别在别处再抄一遍判断）：
 * <ol>
 *   <li><b>登录</b>：{@code SecurityConfig} 的 matcher。</li>
 *   <li><b>角色</b>：管理端点上的 {@code @PreAuthorize("hasRole('ADMIN')")}。
 *       判断「当前用户是不是管理员」要读角色时用 {@link #isAdmin()}，不要再写字符串比较。</li>
 *   <li><b>归属</b>：本类。规则是——<b>列表/统计一律用 {@code eq("user_id", me)} 收窄查询</b>
 *       （它天然不可能返回别人的行，不需要逐行比对）；<b>按 id 取单行再判断的，必须过
 *       {@link #requireOwner}</b>（自己写比较很容易漏掉 null 分支，历史上
 *       {@code requireOwnedList} 就把 {@code user_id IS NULL} 的行判成了「谁都是主人」）。</li>
 * </ol>
 *
 * <p>另外：{@link #requireLogin} 与 {@link #requireOwner} 都刻意把拒绝理由说成「不存在」，
 * 避免通过状态码差异暴露「这条 id 存在但不是你的」。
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
