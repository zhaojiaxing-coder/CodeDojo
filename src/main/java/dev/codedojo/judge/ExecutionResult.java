package dev.codedojo.judge;

public record ExecutionResult(int exitCode, boolean timedOut, String stdout, String stderr, boolean outputTruncated) {
}
