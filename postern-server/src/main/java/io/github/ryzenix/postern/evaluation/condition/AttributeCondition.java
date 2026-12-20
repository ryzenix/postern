package io.github.ryzenix.postern.evaluation.condition;

import io.github.ryzenix.postern.evaluation.model.EvaluationContext;
import io.github.ryzenix.postern.evaluation.operator.Operator;
import io.github.ryzenix.postern.evaluation.operator.Outcome;
import java.util.List;
import java.util.Objects;

/** The leaf of a rule: this attribute, compared with these values, using this operator. */
public record AttributeCondition(String attribute, Operator operator, List<Object> values, boolean negate)
        implements Condition {

    public AttributeCondition {
        Objects.requireNonNull(attribute, "attribute");
        if (attribute.isBlank()) {
            throw new IllegalArgumentException("attribute must not be blank");
        }
        Objects.requireNonNull(operator, "operator");
        values = List.copyOf(Objects.requireNonNull(values, "values"));
    }

    @Override
    public boolean test(EvaluationContext context) {
        Outcome outcome = operator.evaluate(context.attribute(attribute), values);
        return switch (outcome) {
            case MATCH -> !negate;
            case NO_MATCH -> negate;
            case NOT_APPLICABLE -> false; // a comparison that could not be made never matches, even negated
        };
    }
}