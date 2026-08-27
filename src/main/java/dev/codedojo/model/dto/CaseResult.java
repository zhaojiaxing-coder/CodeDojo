package dev.codedojo.model.dto;

import dev.codedojo.model.enums.Verdict;

public record CaseResult(Verdict verdict, String actualOutput, long timeMs) {
}
