package io.github.ryzenix.postern.evaluation.condition;

import io.github.ryzenix.postern.evaluation.model.EvaluationContext;
import java.util.List;
import java.util.Objects;

/** True when at least one child condition is true (OR). Stops at the first true child. */
public record AnyOf(List<Condition> children) implements Condition {

    public AnyOf {
        children = List.copyOf(Objects.requireNonNull(children, "children"));
        if (children.isEmpty()) {
            throw new IllegalArgumentException("an any-group needs at least one condition");
        }
    }

    @Override
    public boolean test(EvaluationContext context) {
        return children.stream().anyMatch(child -> child.test(context));
    }
}