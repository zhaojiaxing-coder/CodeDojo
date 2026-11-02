package com.codedojo.auth.model;

public enum UserStatus {
    ACTIVE,
    DISABLED;

    public String value() {
        return name();
    }

    public static UserStatus from(String value) {
        return DISABLED.name().equalsIgnoreCase(value) ? DISABLED : ACTIVE;
    }
}
