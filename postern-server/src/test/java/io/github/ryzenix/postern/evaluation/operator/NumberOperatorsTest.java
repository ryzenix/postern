package io.github.ryzenix.postern.evaluation.operator;

import static io.github.ryzenix.postern.evaluation.operator.OperatorTestSupport.matches;
import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class NumberOperatorsTest {

    @Test
    void comparesWholeNumbers() {
        assertThat(matches("GT", 5, 3)).isTrue();
        assertThat(matches("GT", 3, 5)).isFalse();
        assertThat(matches("LT", 3, 5)).isTrue();
        assertThat(matches("LT", 5, 3)).isFalse();
    }

    @Test
    void theBoundaryDecidesBetweenStrictAndInclusive() {
        assertThat(matches("GT", 5, 5)).isFalse();
        assertThat(matches("GTE", 5, 5)).isTrue();
        assertThat(matches("LT", 5, 5)).isFalse();
        assertThat(matches("LTE", 5, 5)).isTrue();
        assertThat(matches("LTE", 6, 5)).isFalse();
    }

    @Test
    void numbersOfDifferentTypesCompareByValue() {
        assertThat(matches("GT", 2.5, 2)).isTrue();
        assertThat(matches("LT", 2L, 2.5)).isTrue();
        assertThat(matches("GTE", new BigDecimal("2.50"), 2.5)).isTrue();
        assertThat(matches("LT", 1, 1.0)).isFalse();
    }

    @Test
    void textThatLooksLikeANumberDoesNotMatch() {
        assertThat(matches("GT", "10", 5)).isFalse();
        assertThat(matches("GT", 10, "5")).isFalse();
    }

    @Test
    void unusableInputNeverMatches() {
        assertThat(matches("GT", Double.NaN, 1)).isFalse();
        assertThat(matches("LT", 1, Double.POSITIVE_INFINITY)).isFalse();
        assertThat(matches("GT", null, 1)).isFalse();
        assertThat(matches("GT", 5)).isFalse();
    }

    @Test
    void onlyTheFirstValueIsUsed() {
        assertThat(matches("GT", 5, 3, 100)).isTrue();
    }
}