package com.codedojo.judge.model;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class OutputNormalizerTest {
    @Test
    void stripsTrailingWhitespacePerLine() {
        assertThat(OutputNormalizer.normalize("1  \n2\t\n")).isEqualTo("1\n2");
    }

    @Test
    void stripsTrailingBlankLines() {
        assertThat(OutputNormalizer.normalize("3\n\n\n")).isEqualTo("3");
    }

    @Test
    void keepsInnerWhitespace() {
        assertThat(OutputNormalizer.normalize("a b c")).isEqualTo("a b c");
    }

    @Test
    void doublesMatchWithTolerance() {
        assertThat(OutputNormalizer.doublesMatch("0.1", "0.1000000001")).isTrue();
        assertThat(OutputNormalizer.doublesMatch("0.1", "0.2")).isFalse();
    }
}
