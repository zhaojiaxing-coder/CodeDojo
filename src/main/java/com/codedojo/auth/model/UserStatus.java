package com.codedojo.auth.model;

public enum UserStatus {
    ACTIVE,
    DISABLED;

    public String value() {
        return name();
    }

    public static UserStatus from(String value) {
        for (UserStatus status : values()) {
            if (status.name().equalsIgnoreCase(value)) {
                return status;
            }
        }
        return null;
    }
}
