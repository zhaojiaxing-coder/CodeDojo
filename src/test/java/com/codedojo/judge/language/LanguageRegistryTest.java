package com.codedojo.judge.language;

import com.codedojo.common.BizException;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LanguageRegistryTest {

    private final LanguageRegistry registry =
            new LanguageRegistry(List.of(new JavaLanguage(), new PythonLanguage(), new GoLanguage(), new JavaScriptLanguage()));

    @Test
    void blankDefaultsToJava() {
        assertThat(registry.resolve(null).name()).isEqualTo("Java");
        assertThat(registry.resolve("  ").name()).isEqualTo("Java");
    }

    @Test
    void knownLanguageResolves() {
        assertThat(registry.resolve("Python").name()).isEqualTo("Python");
        assertThat(registry.resolve("JavaScript").name()).isEqualTo("JavaScript");
        assertThat(registry.resolve("javascript").name()).isEqualTo("JavaScript");
        assertThat(registry.resolve("java").name()).isEqualTo("Java");
    }

    @Test
    void unknownLanguageThrowsInsteadOfSilentlyFallingBack() {
        assertThatThrownBy(() -> registry.resolve("Ruby"))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("Ruby");
    }
}
