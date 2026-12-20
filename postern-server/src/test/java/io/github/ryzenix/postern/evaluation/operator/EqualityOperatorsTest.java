package io.github.ryzenix.postern.evaluation.operator;

import static io.github.ryzenix.postern.evaluation.operator.OperatorTestSupport.matches;
import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class EqualityOperatorsTest {

    @Test
    void equalsComparesTextCaseSensitively() {
        assertThat(matches("EQUALS", "pro", "pro")).isTrue();
        assertThat(matches("EQUALS", "pro", "free")).isFalse();
        assertThat(matches("EQUALS", "Pro", "pro")).isFalse();
    }

    @Test
    void equalsComparesNumbersByValueNotByType() {
        assertThat(matches("EQUALS", 42, 42L)).isTrue();
        assertThat(matches("EQUALS", 1, 1.0)).isTrue();
        assertThat(matches("EQUALS", new BigDecimal("2.50"), 2.5)).isTrue();
        assertThat(matches("EQUALS", 1, 2)).isFalse();
    }

    @Test
    void equalsComparesBooleans() {
        assertThat(matches("EQUALS", true, true)).isTrue();
        assertThat(matches("EQUALS", true, false)).isFalse();
    }

    @Test
    void equalsNeverMatchesDifferentKinds() {
        assertThat(matches("EQUALS", "1", 1)).isFalse();
        assertThat(matches("EQUALS", 1, "1")).isFalse();
        assertThat(matches("EQUALS", true, "true")).isFalse();
        assertThat(matches("EQUALS", "true", true)).isFalse();
    }

    @Test
    void equalsUsesOnlyTheFirstValue() {
        assertThat(matches("EQUALS", "b", "b", "a")).isTrue();
        assertThat(matches("EQUALS", "a", "b", "a")).isFalse();
    }

    @Test
    void equalsDoesNotMatchAMissingAttributeOrNoValues() {
        assertThat(matches("EQUALS", null, "pro")).isFalse();
        assertThat(matches("EQUALS", "pro")).isFalse();
    }

    @Test
    void inMatchesAnyListedValue() {
        assertThat(matches("IN", "IN", "US", "IN")).isTrue();
        assertThat(matches("IN", "FR", "US", "IN")).isFalse();
        assertThat(matches("IN", 3, 1, 2, 3)).isTrue();
        assertThat(matches("IN", 4, 1, 2, 3)).isFalse();
        assertThat(matches("IN", 3L, 1, 3)).isTrue();
    }

    @Test
    void inOnlyAcceptsTextAndNumbers() {
        assertThat(matches("IN", true, true)).isFalse();
        assertThat(matches("IN", null, "IN")).isFalse();
    }

    @Test
    void inWithNoValuesNeverMatches() {
        assertThat(matches("IN", "IN")).isFalse();
    }
}