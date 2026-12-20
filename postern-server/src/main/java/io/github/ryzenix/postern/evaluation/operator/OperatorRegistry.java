package io.github.ryzenix.postern.evaluation.operator;

import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** Looks operators up by the name used in rule JSON, such as EQUALS or GTE. */
public final class OperatorRegistry {

    private final Map<String, Operator> operators;

    public OperatorRegistry(Map<String, Operator> operators) {
        this.operators = Map.copyOf(operators);
    }

    /** The registry with every built-in operator. */
    public static OperatorRegistry standard() {
        return new OperatorRegistry(Map.ofEntries(
                Map.entry("EQUALS", StandardOperators.EQUALS),
                Map.entry("IN", StandardOperators.IN),
                Map.entry("CONTAINS", StandardOperators.CONTAINS),
                Map.entry("STARTS_WITH", StandardOperators.STARTS_WITH),
                Map.entry("ENDS_WITH", StandardOperators.ENDS_WITH),
                Map.entry("GT", StandardOperators.GT),
                Map.entry("GTE", StandardOperators.GTE),
                Map.entry("LT", StandardOperators.LT),
                Map.entry("LTE", StandardOperators.LTE),
                Map.entry("SEMVER_EQ", StandardOperators.SEMVER_EQ),
                Map.entry("SEMVER_GT", StandardOperators.SEMVER_GT),
                Map.entry("SEMVER_GTE", StandardOperators.SEMVER_GTE),
                Map.entry("SEMVER_LT", StandardOperators.SEMVER_LT),
                Map.entry("SEMVER_LTE", StandardOperators.SEMVER_LTE)));
    }

    /** Names are case-sensitive: EQUALS exists, equals does not. */
    public Optional<Operator> find(String name) {
        return Optional.ofNullable(operators.get(name));
    }

    public Set<String> names() {
        return operators.keySet();
    }
}