package io.github.ryzenix.postern.evaluation.config;

import io.github.ryzenix.postern.evaluation.model.FlagDefinition;
import io.github.ryzenix.postern.evaluation.model.Rule;
import io.github.ryzenix.postern.evaluation.model.Serve;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * The per-environment part of a flag, parsed from the JSON that is stored and sent in PUT:
 * on or off, the off variation, the rules and the fallthrough. The flag's key and its variations
 * live elsewhere, so {@link #toDefinition} joins them.
 */
public record FlagConfig(boolean enabled, String offVariationKey, List<Rule> rules, Serve fallthrough) {

    public FlagConfig {
        Objects.requireNonNull(offVariationKey, "offVariationKey");
        rules = List.copyOf(Objects.requireNonNull(rules, "rules"));
        Objects.requireNonNull(fallthrough, "fallthrough");
    }

    public FlagDefinition toDefinition(String flagKey, Map<String, Object> variations) {
        return new FlagDefinition(flagKey, enabled, variations, offVariationKey, rules, fallthrough);
    }
}