package io.github.ryzenix.postern.evaluation.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class EvaluationResultTest {

    @Test
    void holdsTheVariationItsValueAndTheReason() {
        var result = new EvaluationResult("on", true, new Reason.Fallthrough());

        assertThat(result.variationKey()).isEqualTo("on");
        assertThat(result.value()).isEqualTo(true);
        assertThat(result.reason().kind()).isEqualTo("FALLTHROUGH");
    }

    @Test
    void alwaysNeedsAReason() {
        assertThatThrownBy(() -> new EvaluationResult("on", true, null))
                .isInstanceOf(NullPointerException.class);
    }
}