package io.github.ryzenix.postern.evaluation.model;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Everything the evaluator needs to know about one flag: its key, whether it is on, the variations it
 * can serve (key to value), the variation served while it is off, the targeting rules in priority order,
 * and what to serve when no rule matches (the fallthrough).
 *
 * <p>A FlagDefinition can only exist if it is consistent: every variation named anywhere is defined,
 * and rule ids are unique. That means the evaluator never has to handle "unknown variation".
 * Variation values must not be null.
 */
public record FlagDefinition(
        String key,
        boolean enabled,
        Map<String, Object> variations,
        String offVariationKey,
        List<Rule> rules,
        Serve fallthrough) {

    public FlagDefinition {
        Checks.requireText(key, "key");
        variations = Map.copyOf(Objects.requireNonNull(variations, "variations"));
        if (variations.isEmpty()) {
            throw new IllegalArgumentException("a flag needs at least one variation");
        }
        for (String variationKey : variations.keySet()) {
            Checks.requireText(variationKey, "variation key");
        }
        Checks.requireText(offVariationKey, "offVariationKey");
        requireDefined(variations, offVariationKey, "offVariationKey");
        rules = List.copyOf(Objects.requireNonNull(rules, "rules"));
        Objects.requireNonNull(fallthrough, "fallthrough");

        Set<String> seenRuleIds = new HashSet<>();
        for (Rule rule : rules) {
            if (!seenRuleIds.add(rule.id())) {
                throw new IllegalArgumentException("duplicate rule id: " + rule.id());
            }
            for (String variationKey : variationKeysOf(rule.serve())) {
                requireDefined(variations, variationKey, "rule '" + rule.id() + "'");
            }
        }
        for (String variationKey : variationKeysOf(fallthrough)) {
            requireDefined(variations, variationKey, "fallthrough");
        }
    }

    /** The value of a variation. Never null for a key that came from this flag's own rules. */
    public Object value(String variationKey) {
        return variations.get(variationKey);
    }

    private static void requireDefined(Map<String, Object> variations, String variationKey, String where) {
        if (!variations.containsKey(variationKey)) {
            throw new IllegalArgumentException(where + " uses unknown variation '" + variationKey + "'");
        }
    }

    private static List<String> variationKeysOf(Serve serve) {
        return switch (serve) {
            case FixedServe fixed -> List.of(fixed.variationKey());
            case RolloutServe rollout -> rollout.splits().stream().map(Split::variationKey).toList();
        };
    }
}