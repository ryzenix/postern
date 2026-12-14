package io.github.ryzenix.postern.evaluation.operator;

import static io.github.ryzenix.postern.evaluation.operator.OperatorTestSupport.outcome;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

class OperatorOutcomeTest {

    @Test
    void aRealComparisonIsAMatchOrANoMatch() {
        assertThat(outcome("EQUALS", "pro", "pro")).isEqualTo(Outcome.MATCH);
        assertThat(outcome("EQUALS", "pro", "free")).isEqualTo(Outcome.NO_MATCH);
        assertThat(outcome("IN", "IN", "US", "IN")).isEqualTo(Outcome.MATCH);
        assertThat(outcome("IN", "FR", "US", "IN")).isEqualTo(Outcome.NO_MATCH);
        assertThat(outcome("CONTAINS", "hello", "ell")).isEqualTo(Outcome.MATCH);
        assertThat(outcome("CONTAINS", "hello", "xyz")).isEqualTo(Outcome.NO_MATCH);
        assertThat(outcome("GT", 5, 3)).isEqualTo(Outcome.MATCH);
        assertThat(outcome("GT", 3, 5)).isEqualTo(Outcome.NO_MATCH);
    }

    @Test
    void aMissingAttributeIsNeverApplicable() {
        for (String name : OperatorRegistry.standard().names()) {
            assertThat(outcome(name, null, "1.0.0")).as(name).isEqualTo(Outcome.NOT_APPLICABLE);
        }
    }

    @Test
    void aWrongTypeIsNotApplicable() {
        assertThat(outcome("GT", "pro", 5)).isEqualTo(Outcome.NOT_APPLICABLE);   // text attribute, number operator
        assertThat(outcome("GT", 5, "3")).isEqualTo(Outcome.NOT_APPLICABLE);     // number attribute, text value
        assertThat(outcome("CONTAINS", 42, "4")).isEqualTo(Outcome.NOT_APPLICABLE);
        assertThat(outcome("EQUALS", "1", 1)).isEqualTo(Outcome.NOT_APPLICABLE);
        assertThat(outcome("EQUALS", true, "true")).isEqualTo(Outcome.NOT_APPLICABLE);
        assertThat(outcome("IN", true, true)).isEqualTo(Outcome.NOT_APPLICABLE);
        assertThat(outcome("IN", 5, "a", "b")).isEqualTo(Outcome.NOT_APPLICABLE);
    }

    @Test
    void missingOrUnusableValuesAreNotApplicable() {
        assertThat(outcome("EQUALS", "a")).isEqualTo(Outcome.NOT_APPLICABLE);
        assertThat(outcome("IN", "a")).isEqualTo(Outcome.NOT_APPLICABLE);
        assertThat(outcome("CONTAINS", "abc")).isEqualTo(Outcome.NOT_APPLICABLE);
        assertThat(outcome("GT", 5)).isEqualTo(Outcome.NOT_APPLICABLE);
        assertThat(outcome("GT", Double.NaN, 1)).isEqualTo(Outcome.NOT_APPLICABLE);
    }

    @Test
    void matchesIsTrueOnlyForAMatch() {
        Operator match = (actual, expected) -> Outcome.MATCH;
        Operator noMatch = (actual, expected) -> Outcome.NO_MATCH;
        Operator notApplicable = (actual, expected) -> Outcome.NOT_APPLICABLE;

        assertThat(match.matches("x", List.of())).isTrue();
        assertThat(noMatch.matches("x", List.of())).isFalse();
        assertThat(notApplicable.matches("x", List.of())).isFalse();
    }
}