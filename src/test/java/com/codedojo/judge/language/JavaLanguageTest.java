package com.codedojo.judge.language;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class JavaLanguageTest {
    @Test
    void javaLanguageCommands() {
        Language lang = new JavaLanguage();
        assertThat(lang.name()).isEqualTo("Java");
        assertThat(lang.sourceFileName()).isEqualTo("Main.java");
        assertThat(lang.compileCommand("Main.java")).containsExactly("javac", "Main.java");
        assertThat(lang.runCommand("Main")).contains("java");
    }
}
