package com.codedojo.security;

import com.codedojo.auth.model.UserRole;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 认证后的请求主体，挂载在 SecurityContext 中。
 */
@Data
@NoArgsConstructor
public class AuthenticatedPrincipal {
    private Long id;
    private String username;
    private UserRole role;

    public AuthenticatedPrincipal(Long id, String username) {
        this(id, username, UserRole.USER);
    }

    public AuthenticatedPrincipal(Long id, String username, UserRole role) {
        this.id = id;
        this.username = username;
        this.role = role == null ? UserRole.USER : role;
    }

    public boolean isAdmin() {
        return role == UserRole.ADMIN;
    }
}
