package io.github.ryzenix.postern.evaluation.operator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class OperatorRegistryTest {

    @Test
    void knowsEveryStandardOperatorByName() {
        assertThat(OperatorRegistry.standard().names()).containsExactlyInAnyOrder(
                "EQUALS", "IN", "CONTAINS", "STARTS_WITH", "ENDS_WITH", "GT", "GTE", "LT", "LTE");
    }

    @Test
    void anUnknownOrDifferentlyCasedNameIsAbsent() {
        var registry = OperatorRegistry.standard();

        assertThat(registry.find("NOPE")).isEmpty();
        assertThat(registry.find("equals")).isEmpty();
    }

    @Test
    void theListOfNamesCannotBeChanged() {
        assertThatThrownBy(() -> OperatorRegistry.standard().names().add("X"))
                .isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void aRegistryKeepsItsOwnCopyOfTheOperators() {
        Map<String, Operator> operators = new HashMap<>();
        operators.put("ALWAYS", (actual, expected) -> true);
        var registry = new OperatorRegistry(operators);

        operators.put("NEVER", (actual, expected) -> false);

        assertThat(registry.names()).containsExactly("ALWAYS");
        assertThat(registry.find("ALWAYS").orElseThrow().matches("x", List.of())).isTrue();
    }
}