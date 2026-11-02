package com.codedojo.question.model.enums;

public enum Difficulty {
    EASY(1, "简单"),
    MEDIUM(2, "中等"),
    HARD(3, "困难");

    public final int value;
    public final String label;

    Difficulty(int value, String label) {
        this.value = value;
        this.label = label;
    }

    public static Difficulty from(Integer value) {
        if (value == null) {
            return null;
        }
        for (Difficulty difficulty : values()) {
            if (difficulty.value == value) {
                return difficulty;
            }
        }
        return null;
    }
}
