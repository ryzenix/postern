package io.github.ryzenix.postern.evaluation.condition;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.ryzenix.postern.evaluation.model.EvaluationContext;
import io.github.ryzenix.postern.evaluation.operator.Operator;
import io.github.ryzenix.postern.evaluation.operator.OperatorRegistry;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class CompositeConditionTest {

    private final Condition yes = context -> true;
    private final Condition no = context -> false;
    private final EvaluationContext anyone = EvaluationContext.of("user-1");

    @Test
    void allOfNeedsEveryChild() {
        assertThat(new AllOf(List.of(yes, yes)).test(anyone)).isTrue();
        assertThat(new AllOf(List.of(yes, no)).test(anyone)).isFalse();
    }

    @Test
    void anyOfNeedsOneChild() {
        assertThat(new AnyOf(List.of(no, yes)).test(anyone)).isTrue();
        assertThat(new AnyOf(List.of(no, no)).test(anyone)).isFalse();
    }

    @Test
    void neitherAcceptsAnEmptyList() {
        assertThatThrownBy(() -> new AllOf(List.of())).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new AnyOf(List.of())).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void theyStopAsSoonAsTheAnswerIsKnown() {
        var calls = new AtomicInteger();
        Condition counting = context -> {
            calls.incrementAndGet();
            return true;
        };

        new AllOf(List.of(no, counting)).test(anyone);
        new AnyOf(List.of(yes, counting)).test(anyone);

        assertThat(calls).hasValue(0);
    }

    @Test
    void theyCanBeNestedToAnyDepth() {
        // country is IN, AND (plan is pro OR app version is at least 2.0.0)
        var rule = new AllOf(List.of(
                equalsCondition("country", "IN"),
                new AnyOf(List.of(equalsCondition("plan", "pro"), semverAtLeast("appVersion", "2.0.0")))));

        assertThat(rule.test(user("IN", "free", "2.3.0"))).isTrue();
        assertThat(rule.test(user("IN", "pro", "1.0.0"))).isTrue();
        assertThat(rule.test(user("IN", "free", "1.0.0"))).isFalse();
        assertThat(rule.test(user("US", "pro", "2.3.0"))).isFalse();
    }

    @Test
    void theyKeepTheirOwnCopyOfTheChildren() {
        List<Condition> children = new ArrayList<>(List.of(yes));
        var all = new AllOf(children);

        children.add(no);

        assertThat(all.test(anyone)).isTrue();
        assertThatThrownBy(() -> all.children().add(no)).isInstanceOf(UnsupportedOperationException.class);
    }

    private static Condition equalsCondition(String attribute, String value) {
        Operator equals = OperatorRegistry.standard().find("EQUALS").orElseThrow();
        return new AttributeCondition(attribute, equals, List.of(value), false);
    }

    private static Condition semverAtLeast(String attribute, String version) {
        Operator atLeast = OperatorRegistry.standard().find("SEMVER_GTE").orElseThrow();
        return new AttributeCondition(attribute, atLeast, List.of(version), false);
    }

    private static EvaluationContext user(String country, String plan, String appVersion) {
        return new EvaluationContext(
                "user-1", Map.of("country", country, "plan", plan, "appVersion", appVersion));
    }
}