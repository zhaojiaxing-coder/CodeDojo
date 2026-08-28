package com.codedojo.security;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 登录用户主体，挂载在 SecurityContext 中。
 */
@Data
@NoArgsConstructor
public class LoginUser {
    private Long id;
    private String username;
    /** USER / ADMIN */
    private String role;

    public LoginUser(Long id, String username) {
        this(id, username, "USER");
    }

    public LoginUser(Long id, String username, String role) {
        this.id = id;
        this.username = username;
        this.role = role == null ? "USER" : role;
    }

    public boolean isAdmin() {
        return "ADMIN".equals(role);
    }
}
