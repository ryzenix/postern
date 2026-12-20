package io.github.ryzenix.postern.evaluation.condition;

import io.github.ryzenix.postern.evaluation.model.EvaluationContext;
import java.util.List;
import java.util.Objects;

/** True only when every child condition is true (AND). Stops at the first false child. */
public record AllOf(List<Condition> children) implements Condition {

    public AllOf {
        children = List.copyOf(Objects.requireNonNull(children, "children"));
        if (children.isEmpty()) {
            throw new IllegalArgumentException("an all-group needs at least one condition");
        }
    }

    @Override
    public boolean test(EvaluationContext context) {
        return children.stream().allMatch(child -> child.test(context));
    }
}