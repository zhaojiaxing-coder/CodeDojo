package dev.codedojo.judge;

public interface Language {
    String name();

    String sourceFileName();

    String[] compileCommand(String sourceFile);

    String[] runCommand(String className);

    String template();
}
