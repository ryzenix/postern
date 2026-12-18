package io.github.ryzenix.postern.evaluation.config;

import io.github.ryzenix.postern.evaluation.model.Split;
import io.github.ryzenix.postern.evaluation.operator.Operator;
import io.github.ryzenix.postern.evaluation.operator.OperatorRegistry;
import io.github.ryzenix.postern.evaluation.operator.Outcome;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;

/**
 * Checks a parsed flag-config document (plain maps, lists, strings, numbers and booleans) against the rules
 * of the config format, and reports EVERY problem it finds, not just the first.
 *
 * <p>It checks the shape (required fields, types, no unknown fields), the limits (20 rules, 50 conditions per
 * rule, 100 values per condition, nesting depth 3), operator names, value types per operator, unique rule ids,
 * that every variation named exists, and that rollout weights total 10,000. If it reports nothing,
 * {@link RuleParser} can build the domain objects without any further checks.
 */
public final class RuleValidator {

    public static final int MAX_RULES = 20;
    public static final int MAX_CONDITIONS_PER_RULE = 50;
    public static final int MAX_VALUES_PER_CONDITION = 100;
    public static final int MAX_NESTING_DEPTH = 3;

    /** Stop collecting after this many, so one huge broken document cannot produce a huge error. */
    private static final int MAX_PROBLEMS = 100;

    private enum Kind { STRING, NUMBER, BOOLEAN }

    /** What an operator accepts: how many values, and of which kinds. */
    private record Spec(int maxValues, Set<Kind> kinds) {}

    private static final Spec ANY_VALUES = new Spec(MAX_VALUES_PER_CONDITION, Set.of());

    private static final Map<String, Spec> SPECS = Map.ofEntries(
            Map.entry("EQUALS", new Spec(1, Set.of(Kind.STRING, Kind.NUMBER, Kind.BOOLEAN))),
            Map.entry("IN", new Spec(MAX_VALUES_PER_CONDITION, Set.of(Kind.STRING, Kind.NUMBER))),
            Map.entry("CONTAINS", new Spec(MAX_VALUES_PER_CONDITION, Set.of(Kind.STRING))),
            Map.entry("STARTS_WITH", new Spec(MAX_VALUES_PER_CONDITION, Set.of(Kind.STRING))),
            Map.entry("ENDS_WITH", new Spec(MAX_VALUES_PER_CONDITION, Set.of(Kind.STRING))),
            Map.entry("GT", new Spec(1, Set.of(Kind.NUMBER))),
            Map.entry("GTE", new Spec(1, Set.of(Kind.NUMBER))),
            Map.entry("LT", new Spec(1, Set.of(Kind.NUMBER))),
            Map.entry("LTE", new Spec(1, Set.of(Kind.NUMBER))),
            Map.entry("SEMVER_EQ", new Spec(1, Set.of(Kind.STRING))),
            Map.entry("SEMVER_GT", new Spec(1, Set.of(Kind.STRING))),
            Map.entry("SEMVER_GTE", new Spec(1, Set.of(Kind.STRING))),
            Map.entry("SEMVER_LT", new Spec(1, Set.of(Kind.STRING))),
            Map.entry("SEMVER_LTE", new Spec(1, Set.of(Kind.STRING))));

    private final OperatorRegistry operators;

    public RuleValidator(OperatorRegistry operators) {
        this.operators = Objects.requireNonNull(operators, "operators");
    }

    /**
     * @param document      the parsed JSON document
     * @param variationKeys the variation keys the flag defines; every variation named in the config must be one of them
     * @return every problem found; empty when the document is valid
     */
    public List<ConfigProblem> validate(Object document, Set<String> variationKeys) {
        Objects.requireNonNull(variationKeys, "variationKeys");
        Run run = new Run(variationKeys);
        run.config(document);
        return List.copyOf(run.problems);
    }

    /** One validation pass; holds the problems found so far. */
    private final class Run {

        private final Set<String> variationKeys;
        private final List<ConfigProblem> problems = new ArrayList<>();
        private int conditionsInThisRule;

        Run(Set<String> variationKeys) {
            this.variationKeys = variationKeys;
        }

        private void problem(String path, String message) {
            if (problems.size() < MAX_PROBLEMS) {
                problems.add(new ConfigProblem(path, message));
            }
        }

        // ---- the whole document ----

        void config(Object document) {
            Map<String, Object> config = object(document, "$");
            if (config == null) {
                return;
            }
            rejectUnknownFields(config, "$", Set.of("enabled", "offVariation", "rules", "fallthrough"));
            requireBoolean(config, "enabled", "$");
            String off = requireString(config, "offVariation", "$");
            if (off != null) {
                requireKnownVariation(off, "$.offVariation");
            }
            rules(config);
            if (!config.containsKey("fallthrough")) {
                problem("$.fallthrough", "is required");
            } else {
                serve(config.get("fallthrough"), "$.fallthrough");
            }
        }

        // ---- rules ----

        private void rules(Map<String, Object> config) {
            String path = "$.rules";
            if (!config.containsKey("rules")) {
                problem(path, "is required");
                return;
            }
            if (!(config.get("rules") instanceof List<?> rules)) {
                problem(path, "must be an array");
                return;
            }
            if (rules.size() > MAX_RULES) {
                problem(path, "at most " + MAX_RULES + " rules are allowed but there are " + rules.size());
            }
            Set<String> seenIds = new HashSet<>();
            for (int i = 0; i < rules.size(); i++) {
                rule(rules.get(i), path + "[" + i + "]", seenIds);
            }
        }

        private void rule(Object node, String path, Set<String> seenIds) {
            Map<String, Object> rule = object(node, path);
            if (rule == null) {
                return;
            }
            rejectUnknownFields(rule, path, Set.of("id", "description", "conditions", "serve"));
            String id = requireString(rule, "id", path);
            if (id != null && !seenIds.add(id)) {
                problem(path + ".id", "duplicate rule id '" + id + "'");
            }
            if (rule.containsKey("description") && !(rule.get("description") instanceof String)) {
                problem(path + ".description", "must be a string");
            }

            if (!rule.containsKey("conditions")) {
                problem(path + ".conditions", "is required");
            } else {
                conditionsInThisRule = 0;
                condition(rule.get("conditions"), path + ".conditions", 1);
                if (conditionsInThisRule > MAX_CONDITIONS_PER_RULE) {
                    problem(path + ".conditions", "a rule can have at most " + MAX_CONDITIONS_PER_RULE
                            + " conditions but this one has " + conditionsInThisRule);
                }
            }

            if (!rule.containsKey("serve")) {
                problem(path + ".serve", "is required");
            } else {
                serve(rule.get("serve"), path + ".serve");
            }
        }

        // ---- conditions: a tree of all / any groups with attribute comparisons at the leaves ----

        private void condition(Object node, String path, int depth) {
            Map<String, Object> map = object(node, path);
            if (map == null) {
                return;
            }
            boolean hasAll = map.containsKey("all");
            boolean hasAny = map.containsKey("any");
            if (hasAll && hasAny) {
                problem(path, "must contain exactly one of 'all' or 'any', not both");
            } else if (hasAll || hasAny) {
                group(map, path, hasAll ? "all" : "any", depth);
            } else if (map.containsKey("attribute") || map.containsKey("operator")
                    || map.containsKey("values") || map.containsKey("negate")) {
                leaf(map, path);
            } else {
                problem(path, "must be an 'all' group, an 'any' group, or a condition with attribute, operator and values");
            }
        }

        private void group(Map<String, Object> map, String path, String key, int depth) {
            rejectUnknownFields(map, path, Set.of(key));
            if (depth > MAX_NESTING_DEPTH) {
                problem(path, "nesting is too deep: at most " + MAX_NESTING_DEPTH + " levels of all/any groups are allowed");
                return;
            }
            String childrenPath = path + "." + key;
            if (!(map.get(key) instanceof List<?> children)) {
                problem(childrenPath, "must be an array");
                return;
            }
            if (children.isEmpty()) {
                problem(childrenPath, "must contain at least one condition");
                return;
            }
            for (int i = 0; i < children.size(); i++) {
                condition(children.get(i), childrenPath + "[" + i + "]", depth + 1);
            }
        }

        private void leaf(Map<String, Object> map, String path) {
            conditionsInThisRule++;
            rejectUnknownFields(map, path, Set.of("attribute", "operator", "values", "negate"));
            requireString(map, "attribute", path);
            String operatorName = requireString(map, "operator", path);
            Operator operator = null;
            if (operatorName != null) {
                Optional<Operator> found = operators.find(operatorName);
                if (found.isPresent()) {
                    operator = found.get();
                } else {
                    problem(path + ".operator", "unknown operator '" + operatorName + "'; use one of "
                            + new TreeSet<>(operators.names()));
                }
            }
            if (map.containsKey("negate") && !(map.get("negate") instanceof Boolean)) {
                problem(path + ".negate", "must be true or false");
            }
            values(map, path + ".values", operatorName, operator);
        }

        private void values(Map<String, Object> map, String path, String operatorName, Operator operator) {
            if (!map.containsKey("values")) {
                problem(path, "is required");
                return;
            }
            if (!(map.get("values") instanceof List<?> values)) {
                problem(path, "must be an array");
                return;
            }
            Spec spec = operatorName == null ? ANY_VALUES : SPECS.getOrDefault(operatorName, ANY_VALUES);
            boolean valid = true;
            if (values.isEmpty()) {
                problem(path, "must contain at least one value");
                valid = false;
            } else if (values.size() > spec.maxValues()) {
                problem(path, spec.maxValues() == 1
                        ? "operator " + operatorName + " takes exactly one value but there are " + values.size()
                        : "at most " + spec.maxValues() + " values are allowed but there are " + values.size());
                valid = false;
            }
            for (int i = 0; i < values.size(); i++) {
                valid &= value(values.get(i), path + "[" + i + "]", operatorName, spec);
            }
            // Ask the operator itself whether the value is usable, so "valid semver" has one definition.
            if (valid && operator != null && operatorName.startsWith("SEMVER_")) {
                if (operator.evaluate("1.0.0", new ArrayList<Object>(values)) == Outcome.NOT_APPLICABLE) {
                    problem(path + "[0]", "is not a valid semantic version; use MAJOR.MINOR.PATCH such as 2.1.0");
                }
            }
        }

        private boolean value(Object value, String path, String operatorName, Spec spec) {
            Kind kind = switch (value) {
                case null -> null;
                case String s -> Kind.STRING;
                case Number n -> Kind.NUMBER;
                case Boolean b -> Kind.BOOLEAN;
                default -> null;
            };
            if (kind == null) {
                problem(path, value == null ? "must not be null" : "must be a string, number or boolean");
                return false;
            }
            if (!spec.kinds().isEmpty() && !spec.kinds().contains(kind)) {
                problem(path, "operator " + operatorName + " needs " + describe(spec.kinds()) + " values");
                return false;
            }
            return true;
        }

        private String describe(Set<Kind> kinds) {
            List<String> names = kinds.stream().map(k -> k.name().toLowerCase()).sorted().toList();
            return String.join(" or ", names);
        }

        // ---- serve: one fixed variation, or a rollout ----

        private void serve(Object node, String path) {
            Map<String, Object> serve = object(node, path);
            if (serve == null) {
                return;
            }
            rejectUnknownFields(serve, path, Set.of("variation", "rollout"));
            boolean hasVariation = serve.containsKey("variation");
            boolean hasRollout = serve.containsKey("rollout");
            if (hasVariation == hasRollout) {
                problem(path, "must contain exactly one of 'variation' or 'rollout'");
            } else if (hasVariation) {
                String variation = requireString(serve, "variation", path);
                if (variation != null) {
                    requireKnownVariation(variation, path + ".variation");
                }
            } else {
                rollout(serve.get("rollout"), path + ".rollout");
            }
        }

        private void rollout(Object node, String path) {
            Map<String, Object> rollout = object(node, path);
            if (rollout == null) {
                return;
            }
            rejectUnknownFields(rollout, path, Set.of("splits"));
            String splitsPath = path + ".splits";
            if (!rollout.containsKey("splits")) {
                problem(splitsPath, "is required");
                return;
            }
            if (!(rollout.get("splits") instanceof List<?> splits)) {
                problem(splitsPath, "must be an array");
                return;
            }
            if (splits.isEmpty()) {
                problem(splitsPath, "must contain at least one split");
                return;
            }
            long total = 0;
            boolean allWeightsValid = true;
            for (int i = 0; i < splits.size(); i++) {
                Long weight = split(splits.get(i), splitsPath + "[" + i + "]");
                if (weight == null) {
                    allWeightsValid = false;
                } else {
                    total += weight;
                }
            }
            if (allWeightsValid && total != Split.TOTAL_WEIGHT) {
                problem(splitsPath, "weights must add up to " + Split.TOTAL_WEIGHT + " but add up to " + total);
            }
        }

        /** Returns the weight if it is valid, otherwise null. */
        private Long split(Object node, String path) {
            Map<String, Object> split = object(node, path);
            if (split == null) {
                return null;
            }
            rejectUnknownFields(split, path, Set.of("variation", "weight"));
            String variation = requireString(split, "variation", path);
            if (variation != null) {
                requireKnownVariation(variation, path + ".variation");
            }
            String weightPath = path + ".weight";
            if (!split.containsKey("weight")) {
                problem(weightPath, "is required");
                return null;
            }
            Object weight = split.get("weight");
            if ((weight instanceof Integer || weight instanceof Long)
                    && ((Number) weight).longValue() >= 0
                    && ((Number) weight).longValue() <= Split.TOTAL_WEIGHT) {
                return ((Number) weight).longValue();
            }
            problem(weightPath, "must be a whole number between 0 and " + Split.TOTAL_WEIGHT);
            return null;
        }

        // ---- small shared checks ----

        private void requireKnownVariation(String variation, String path) {
            if (!variationKeys.contains(variation)) {
                problem(path, "unknown variation '" + variation + "'");
            }
        }

        /** The node as a map, or null (after recording a problem) if it is not a JSON object. */
        @SuppressWarnings("unchecked")
        private Map<String, Object> object(Object node, String path) {
            if (node instanceof Map<?, ?> map) {
                return (Map<String, Object>) map;
            }
            problem(path, "must be an object");
            return null;
        }

        private void rejectUnknownFields(Map<String, Object> map, String path, Set<String> allowed) {
            for (String key : map.keySet()) {
                if (!allowed.contains(key)) {
                    problem(path + "." + key, "unknown field");
                }
            }
        }

        private void requireBoolean(Map<String, Object> map, String key, String parentPath) {
            String path = parentPath + "." + key;
            if (!map.containsKey(key)) {
                problem(path, "is required");
            } else if (!(map.get(key) instanceof Boolean)) {
                problem(path, "must be true or false");
            }
        }

        /** The string if present and not blank, otherwise null (after recording a problem). */
        private String requireString(Map<String, Object> map, String key, String parentPath) {
            String path = parentPath + "." + key;
            if (!map.containsKey(key)) {
                problem(path, "is required");
                return null;
            }
            if (!(map.get(key) instanceof String text)) {
                problem(path, "must be a string");
                return null;
            }
            if (text.isBlank()) {
                problem(path, "must not be blank");
                return null;
            }
            return text;
        }
    }
}