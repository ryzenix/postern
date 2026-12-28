package io.github.ryzenix.postern.flags.domain;

import io.github.ryzenix.postern.evaluation.config.FlagConfig;
import io.github.ryzenix.postern.evaluation.config.RuleParser;
import java.util.Objects;
import java.util.Set;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * A flag config that has passed the M1 parser, split into the parts the database stores. If you hold a
 * {@code NewConfig}, its JSON is valid for the flag it was checked against.
 *
 * <p>The rules and the fallthrough are kept as the JSON the client sent, not rebuilt from the parsed
 * objects: the parsed objects do not keep things like a rule's description, and rebuilding would lose them.
 *
 * @param rulesJson       a JSON array
 * @param fallthroughJson a JSON object
 */
public record NewConfig(boolean enabled, String offVariationKey, String rulesJson, String fallthroughJson) {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    public NewConfig {
        Objects.requireNonNull(offVariationKey, "offVariationKey");
        Objects.requireNonNull(rulesJson, "rulesJson");
        Objects.requireNonNull(fallthroughJson, "fallthroughJson");
    }

    /**
     * @param variationKeys the variation keys of the flag; the config may only use these
     * @throws io.github.ryzenix.postern.evaluation.config.InvalidConfigException carrying every problem
     */
    public static NewConfig parse(RuleParser parser, String json, Set<String> variationKeys) {
        FlagConfig config = parser.parse(json, variationKeys);
        JsonNode document = JSON.readTree(json); // the parser has accepted it, so this cannot fail
        return new NewConfig(
                config.enabled(),
                config.offVariationKey(),
                document.get("rules").toString(),
                document.get("fallthrough").toString());
    }
}