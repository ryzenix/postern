package io.github.ryzenix.postern.evaluation.operator;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.function.BiPredicate;
import java.util.function.IntPredicate;

/** The built-in operators. None of them ever throws: odd input is reported as NOT_APPLICABLE. */
final class StandardOperators {

    private StandardOperators() {}

    static final Operator EQUALS = (actual, expected) -> {
        if (expected.isEmpty() || !sameKind(actual, expected.get(0))) {
            return Outcome.NOT_APPLICABLE;
        }
        return Outcome.of(equalValues(actual, expected.get(0)));
    };

    static final Operator IN = (actual, expected) -> {
        boolean allowedKind = actual instanceof String || asNumber(actual) != null;
        if (!allowedKind || expected.stream().noneMatch(value -> sameKind(actual, value))) {
            return Outcome.NOT_APPLICABLE;
        }
        return Outcome.of(expected.stream().anyMatch(value -> equalValues(actual, value)));
    };

    static final Operator CONTAINS = anyText(String::contains);
    static final Operator STARTS_WITH = anyText(String::startsWith);
    static final Operator ENDS_WITH = anyText(String::endsWith);

    static final Operator GT = compareWithFirst(result -> result > 0);
    static final Operator GTE = compareWithFirst(result -> result >= 0);
    static final Operator LT = compareWithFirst(result -> result < 0);
    static final Operator LTE = compareWithFirst(result -> result <= 0);

    static final Operator SEMVER_EQ = semverWithFirst(result -> result == 0);
    static final Operator SEMVER_GT = semverWithFirst(result -> result > 0);
    static final Operator SEMVER_GTE = semverWithFirst(result -> result >= 0);
    static final Operator SEMVER_LT = semverWithFirst(result -> result < 0);
    static final Operator SEMVER_LTE = semverWithFirst(result -> result <= 0);

    /** Text operators: the attribute and at least one listed value must be text. */
    private static Operator anyText(BiPredicate<String, String> test) {
        return (actual, expected) -> {
            if (!(actual instanceof String text)) {
                return Outcome.NOT_APPLICABLE;
            }
            List<String> parts = expected.stream()
                    .filter(String.class::isInstance)
                    .map(String.class::cast)
                    .toList();
            if (parts.isEmpty()) {
                return Outcome.NOT_APPLICABLE;
            }
            return Outcome.of(parts.stream().anyMatch(part -> test.test(text, part)));
        };
    }

    /** Number operators: both the attribute and the first listed value must be numbers. */
    private static Operator compareWithFirst(IntPredicate test) {
        return (actual, expected) -> {
            BigDecimal left = asNumber(actual);
            BigDecimal right = expected.isEmpty() ? null : asNumber(expected.get(0));
            if (left == null || right == null) {
                return Outcome.NOT_APPLICABLE;
            }
            return Outcome.of(test.test(left.compareTo(right)));
        };
    }

    /** SemVer operators: both the attribute and the first listed value must be valid versions. */
    private static Operator semverWithFirst(IntPredicate test) {
        return (actual, expected) -> {
            Optional<SemVer> left = SemVer.parse(actual);
            Optional<SemVer> right = expected.isEmpty() ? Optional.empty() : SemVer.parse(expected.get(0));
            if (left.isEmpty() || right.isEmpty()) {
                return Outcome.NOT_APPLICABLE;
            }
            return Outcome.of(test.test(left.get().compareTo(right.get())));
        };
    }

    /** True when both are numbers, or both are text, or both are booleans. */
    static boolean sameKind(Object left, Object right) {
        return (asNumber(left) != null && asNumber(right) != null)
                || (left instanceof String && right instanceof String)
                || (left instanceof Boolean && right instanceof Boolean);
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