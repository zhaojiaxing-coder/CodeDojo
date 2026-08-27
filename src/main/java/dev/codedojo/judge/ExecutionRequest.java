package dev.codedojo.judge;

public record ExecutionRequest(String workDir, String[] command, String stdin, long timeoutMs, long maxOutputBytes) {
}
