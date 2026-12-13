package io.github.ryzenix.postern.evaluation.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class ReasonTest {

    @Test
    void everyKindHasAClientVisibleName() {
        assertThat(new Reason.Off().kind()).isEqualTo("OFF");
        assertThat(new Reason.RuleMatch("r1").kind()).isEqualTo("RULE_MATCH");
        assertThat(new Reason.Fallthrough().kind()).isEqualTo("FALLTHROUGH");
        assertThat(new Reason.Failure("MISSING_ATTRIBUTE").kind()).isEqualTo("ERROR");
    }

    @Test
    void aRuleMatchNamesTheRule() {
        assertThat(new Reason.RuleMatch("r1").ruleId()).isEqualTo("r1");
        assertThatThrownBy(() -> new Reason.RuleMatch(" ")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void aFailureNeedsACode() {
        assertThatThrownBy(() -> new Reason.Failure("")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void recordsWithTheSameContentAreEqual() {
        assertThat(new Reason.RuleMatch("r1")).isEqualTo(new Reason.RuleMatch("r1"));
        assertThat(new Reason.Off()).isEqualTo(new Reason.Off());
    }
}