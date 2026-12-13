package io.github.ryzenix.postern.evaluation.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.ryzenix.postern.evaluation.condition.Condition;
import org.junit.jupiter.api.Test;

class RuleTest {

    private final Condition always = context -> true;
    private final Serve serveOn = new FixedServe("on");

    @Test
    void holdsAnIdAConditionAndWhatToServe() {
        var rule = new Rule("r1", always, serveOn);

        assertThat(rule.id()).isEqualTo("r1");
        assertThat(rule.condition().test(EvaluationContext.of("user-1"))).isTrue();
        assertThat(rule.serve()).isEqualTo(serveOn);
    }

    @Test
    void rejectsABlankId() {
        assertThatThrownBy(() -> new Rule(" ", always, serveOn)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void rejectsAMissingConditionOrServe() {
        assertThatThrownBy(() -> new Rule("r1", null, serveOn)).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new Rule("r1", always, null)).isInstanceOf(NullPointerException.class);
    }
}