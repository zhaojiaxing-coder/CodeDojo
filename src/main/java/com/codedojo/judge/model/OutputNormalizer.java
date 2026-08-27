package com.codedojo.judge.model;

import java.util.Arrays;

public final class OutputNormalizer {
    private OutputNormalizer() {
    }

    public static String normalize(String raw) {
        if (raw == null) {
            return "";
        }
        String[] lines = raw.split("\n", -1);
        for (int i = 0; i < lines.length; i++) {
            lines[i] = lines[i].stripTrailing();
        }
        int end = lines.length;
        while (end > 0 && lines[end - 1].isEmpty()) {
            end--;
        }
        return String.join("\n", Arrays.copyOf(lines, end));
    }

    public static boolean doublesMatch(String expected, String actual) {
        return Math.abs(Double.parseDouble(expected.trim()) - Double.parseDouble(actual.trim())) < 1e-6;
    }
}
