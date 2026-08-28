package com.codedojo.judge.language;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class JavaScriptLanguageTest {
    @Test
    void javaScriptLanguageCommands() {
        Language lang = new JavaScriptLanguage();
        assertThat(lang.name()).isEqualTo("JavaScript");
        assertThat(lang.sourceFileName()).isEqualTo("main.js");
        assertThat(lang.compileCommand("main.js")).containsExactly("node", "--check", "main.js");
        assertThat(lang.runCommand("Main")).containsExactly("node", "main.js");
    }

    @Test
    void javaScriptTemplateReadsStdin() {
        Language lang = new JavaScriptLanguage();
        assertThat(lang.template()).contains("readFileSync(0, 'utf8')");
        assertThat(lang.template()).contains("main()");
    }
}
