package io.github.ryzenix.postern.evaluation.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

class EvaluationContextTest {

    @Test
    void keepsTheKeyAndAttributes() {
        var context = new EvaluationContext("user-1", Map.of("country", "IN", "plan", "pro"));

        assertThat(context.key()).isEqualTo("user-1");
        assertThat(context.attribute("country")).isEqualTo("IN");
    }

    @Test
    void aMissingAttributeIsNull() {
        assertThat(EvaluationContext.of("user-1").attribute("country")).isNull();
    }

    @Test
    void rejectsABlankOrMissingKey() {
        assertThatThrownBy(() -> EvaluationContext.of("  ")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> EvaluationContext.of(null)).isInstanceOf(NullPointerException.class);
    }

    @Test
    void copiesTheAttributesSoLaterChangesDoNotLeakIn() {
        Map<String, Object> original = new HashMap<>();
        original.put("country", "IN");
        var context = new EvaluationContext("user-1", original);

        original.put("country", "US");

        assertThat(context.attribute("country")).isEqualTo("IN");
    }

    @Test
    void theAttributeMapCannotBeChanged() {
        var context = new EvaluationContext("user-1", Map.of("country", "IN"));

        assertThatThrownBy(() -> context.attributes().put("plan", "pro"))
                .isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void rejectsNullAttributeValues() {
        Map<String, Object> withNull = new HashMap<>();
        withNull.put("country", null);

        assertThatThrownBy(() -> new EvaluationContext("user-1", withNull))
                .isInstanceOf(NullPointerException.class);
    }
}