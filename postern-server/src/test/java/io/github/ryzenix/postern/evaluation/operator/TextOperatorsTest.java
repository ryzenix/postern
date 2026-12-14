package io.github.ryzenix.postern.evaluation.operator;

import static io.github.ryzenix.postern.evaluation.operator.OperatorTestSupport.matches;
import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class TextOperatorsTest {

    @Test
    void containsFindsAnyListedText() {
        assertThat(matches("CONTAINS", "hello world", "wor")).isTrue();
        assertThat(matches("CONTAINS", "hello", "xyz", "ell")).isTrue();
        assertThat(matches("CONTAINS", "hello", "xyz")).isFalse();
    }

    @Test
    void containsIsCaseSensitive() {
        assertThat(matches("CONTAINS", "Hello", "hello")).isFalse();
    }

    @Test
    void startsWithAndEndsWith() {
        assertThat(matches("STARTS_WITH", "appVersion", "app")).isTrue();
        assertThat(matches("STARTS_WITH", "appVersion", "Version")).isFalse();
        assertThat(matches("ENDS_WITH", "appVersion", "Version")).isTrue();
        assertThat(matches("ENDS_WITH", "appVersion", "app")).isFalse();
        assertThat(matches("ENDS_WITH", "a@x.com", "@y.com", "@x.com")).isTrue();
    }

    @Test
    void textOperatorsIgnoreNonTextValues() {
        assertThat(matches("CONTAINS", 42, "4")).isFalse();
        assertThat(matches("CONTAINS", "abc", 1, "b")).isTrue();
        assertThat(matches("STARTS_WITH", null, "a")).isFalse();
    }

    @Test
    void textOperatorsNeverMatchWithoutValues() {
        assertThat(matches("CONTAINS", "abc")).isFalse();
        assertThat(matches("STARTS_WITH", "abc")).isFalse();
        assertThat(matches("ENDS_WITH", "abc")).isFalse();
    }
}