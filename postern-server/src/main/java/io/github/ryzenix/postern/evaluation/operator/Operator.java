package io.github.ryzenix.postern.evaluation.operator;

import java.util.List;

/** One way of comparing a user's attribute with the values written in a rule. */
@FunctionalInterface
public interface Operator {

    /**
     * Compares the user's attribute with the rule's values. Never throws.
     * Returns NOT_APPLICABLE when the comparison cannot be made: a missing attribute (null),
     * a wrong type or missing values.
     */
    Outcome evaluate(Object actual, List<Object> expected);

    /** True only for a real match. A failed or impossible comparison is false. */
    default boolean matches(Object actual, List<Object> expected) {
        return evaluate(actual, expected) == Outcome.MATCH;
    }
}