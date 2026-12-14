package io.github.ryzenix.postern.evaluation.operator;

import java.util.List;

/** One way of comparing a user's attribute with the values written in a rule. */
@FunctionalInterface
public interface Operator {

    /**
     * Returns true when the attribute value satisfies the rule's values.
     * Never throws: a missing attribute (null), a wrong type or missing values simply do not match.
     */
    boolean matches(Object actual, List<Object> expected);
}