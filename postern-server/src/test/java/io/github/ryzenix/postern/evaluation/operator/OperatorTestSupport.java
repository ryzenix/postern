package io.github.ryzenix.postern.evaluation.operator;

import java.util.List;

/** Lets the operator tests read like sentences: matches("GT", 5, 3). */
final class OperatorTestSupport {

    private OperatorTestSupport() {}

    static boolean matches(String operator, Object actual, Object... expected) {
        Operator found = OperatorRegistry.standard().find(operator).orElseThrow();
        return found.matches(actual, List.of(expected));
    }
}