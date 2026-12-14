package io.github.ryzenix.postern.evaluation.operator;

import java.util.List;

/** Lets the operator tests read like sentences: matches("GT", 5, 3) or outcome("GT", "x", 3). */
final class OperatorTestSupport {

    private OperatorTestSupport() {}

    static boolean matches(String operator, Object actual, Object... expected) {
        return find(operator).matches(actual, List.of(expected));
    }

    static Outcome outcome(String operator, Object actual, Object... expected) {
        return find(operator).evaluate(actual, List.of(expected));
    }

    private static Operator find(String operator) {
        return OperatorRegistry.standard().find(operator).orElseThrow();
    }
}