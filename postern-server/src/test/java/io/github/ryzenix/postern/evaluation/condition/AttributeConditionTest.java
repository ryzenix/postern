package io.github.ryzenix.postern.evaluation.condition;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.ryzenix.postern.evaluation.model.EvaluationContext;
import io.github.ryzenix.postern.evaluation.operator.Operator;
import io.github.ryzenix.postern.evaluation.operator.OperatorRegistry;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class AttributeConditionTest {

    private static AttributeCondition condition(String operator, String attribute, boolean negate, Object... values) {
        Operator found = OperatorRegistry.standard().find(operator).orElseThrow();
        return new AttributeCondition(attribute, found, List.of(values), negate);
    }

    private static EvaluationContext user(Map<String, Object> attributes) {
        return new EvaluationContext("user-1", attributes);
    }

    @Test
    void matchesWhenTheOperatorMatches() {
        var rule = condition("IN", "country", false, "IN", "US");

        assertThat(rule.test(user(Map.of("country", "IN")))).isTrue();
        assertThat(rule.test(user(Map.of("country", "FR")))).isFalse();
    }

    @Test
    void negateFlipsARealComparison() {
        var notPro = condition("EQUALS", "plan", true, "pro");

        assertThat(notPro.test(user(Map.of("plan", "free")))).isTrue();
        assertThat(notPro.test(user(Map.of("plan", "pro")))).isFalse();
    }

    @Test
    void aMissingAttributeNeverMatchesNotEvenWhenNegated() {
        var plain = condition("EQUALS", "plan", false, "pro");
        var negated = condition("EQUALS", "plan", true, "pro");
        var noPlan = user(Map.of("country", "IN"));

        assertThat(plain.test(noPlan)).isFalse();
        assertThat(negated.test(noPlan)).isFalse();
    }

    @Test
    void aWrongTypeNeverMatchesNotEvenWhenNegated() {
        var adults = condition("GT", "age", false, 17);
        var notAdults = condition("GT", "age", true, 17);
        var textAge = user(Map.of("age", "unknown"));

        assertThat(adults.test(textAge)).isFalse();
        assertThat(notAdults.test(textAge)).isFalse();
    }

    @Test
    void unusableRuleValuesNeverMatchNotEvenWhenNegated() {
        var broken = condition("GT", "age", true, "not-a-number");

        assertThat(broken.test(user(Map.of("age", 20)))).isFalse();
    }

    @Test
    void worksWithSemVerAttributes() {
        var recent = condition("SEMVER_GTE", "appVersion", false, "2.1.0");

        assertThat(recent.test(user(Map.of("appVersion", "2.10.0")))).isTrue();
        assertThat(recent.test(user(Map.of("appVersion", "2.0.9")))).isFalse();
    }

    @Test
    void rejectsABlankAttributeAndMissingParts() {
        Operator equals = OperatorRegistry.standard().find("EQUALS").orElseThrow();

        assertThatThrownBy(() -> new AttributeCondition(" ", equals, List.of("x"), false))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new AttributeCondition("plan", null, List.of("x"), false))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new AttributeCondition("plan", equals, null, false))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    void keepsItsOwnCopyOfTheValues() {
        Operator equals = OperatorRegistry.standard().find("EQUALS").orElseThrow();
        List<Object> values = new ArrayList<>(List.of("pro"));
        var rule = new AttributeCondition("plan", equals, values, false);

        values.add("free");

        assertThat(rule.values()).containsExactly("pro");
    }
}