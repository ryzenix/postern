package io.github.ryzenix.postern.evaluation.operator;

import java.math.BigDecimal;
import java.util.function.BiPredicate;
import java.util.function.IntPredicate;

/** The built-in operators. None of them ever throws: odd input simply does not match. */
final class StandardOperators {

    private StandardOperators() {}

    static final Operator EQUALS = (actual, expected) ->
            !expected.isEmpty() && equalValues(actual, expected.get(0));

    static final Operator IN = (actual, expected) ->
            (actual instanceof String || asNumber(actual) != null)
                    && expected.stream().anyMatch(value -> equalValues(actual, value));

    static final Operator CONTAINS = anyText(String::contains);
    static final Operator STARTS_WITH = anyText(String::startsWith);
    static final Operator ENDS_WITH = anyText(String::endsWith);

    static final Operator GT = compareWithFirst(result -> result > 0);
    static final Operator GTE = compareWithFirst(result -> result >= 0);
    static final Operator LT = compareWithFirst(result -> result < 0);
    static final Operator LTE = compareWithFirst(result -> result <= 0);

    /** Text operators: the attribute must be text, and any listed text may satisfy the test. */
    private static Operator anyText(BiPredicate<String, String> test) {
        return (actual, expected) -> actual instanceof String text
                && expected.stream().anyMatch(value -> value instanceof String part && test.test(text, part));
    }

    /** Number operators: both the attribute and the first listed value must be numbers. */
    private static Operator compareWithFirst(IntPredicate test) {
        return (actual, expected) -> {
            BigDecimal left = asNumber(actual);
            BigDecimal right = expected.isEmpty() ? null : asNumber(expected.get(0));
            return left != null && right != null && test.test(left.compareTo(right));
        };
    }

    /** Equal when both are numbers of equal value, or both are the same text, or the same boolean. */
    static boolean equalValues(Object actual, Object expected) {
        BigDecimal left = asNumber(actual);
        BigDecimal right = asNumber(expected);
        if (left != null && right != null) {
            return left.compareTo(right) == 0;
        }
        if (actual instanceof String && expected instanceof String) {
            return actual.equals(expected);
        }
        if (actual instanceof Boolean && expected instanceof Boolean) {
            return actual.equals(expected);
        }
        return false;
    }

    /** Returns the value as an exact decimal, or null when it is not a usable number. */
    static BigDecimal asNumber(Object value) {
        if (value instanceof Number number) {
            try {
                return new BigDecimal(number.toString());
            } catch (NumberFormatException e) {
                return null; // NaN and infinity are not usable numbers
            }
        }
        return null;
    }
}