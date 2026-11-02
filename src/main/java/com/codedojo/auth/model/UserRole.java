package com.codedojo.auth.model;

import java.util.Locale;

/**
 * 账号角色。数据库与 JWT 中保存稳定的字符串值，Java 代码只使用枚举。
 */
public enum UserRole {
    USER,
    ADMIN;

    public String value() {
        return name();
    }

    public String authority() {
        return "ROLE_" + name();
    }

    public static UserRole from(String value) {
        if (value == null || value.isBlank()) {
            return USER;
        }
        try {
            return valueOf(value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ignored) {
            return USER;
        }
    }
}
