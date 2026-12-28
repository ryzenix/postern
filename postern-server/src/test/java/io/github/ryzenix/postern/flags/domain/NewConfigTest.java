package io.github.ryzenix.postern.flags.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.github.ryzenix.postern.evaluation.config.ConfigProblem;
import io.github.ryzenix.postern.evaluation.config.InvalidConfigException;
import io.github.ryzenix.postern.evaluation.config.RuleParser;
import io.github.ryzenix.postern.evaluation.operator.OperatorRegistry;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class NewConfigTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final Set<String> ON_OFF = Set.of("on", "off");

    private static final String VALID = """
            {
              "enabled": true,
              "offVariation": "off",
              "rules": [
                {
                  "id": "r1",
                  "description": "Pro users",
                  "conditions": {"attribute": "plan", "operator": "EQUALS", "values": ["pro"]},
                  "serve": {"variation": "on"}
                }
              ],
              "fallthrough": {"variation": "off"}
            }
            """;

    private static final String NO_RULES = """
            {"enabled": false, "offVariation": "off", "rules": [], "fallthrough": {"variation": "on"}}
            """;

    private static final String COLOURS = """
            {"enabled": true, "offVariation": "red",
             "rules": [{"id": "r1",
                        "conditions": {"attribute": "plan", "operator": "EQUALS", "values": ["pro"]},
                        "serve": {"variation": "blue"}}],
             "fallthrough": {"variation": "red"}}
            """;

    private final RuleParser parser = new RuleParser(OperatorRegistry.standard());

    private NewConfig parse(String json) {
        return NewConfig.parse(parser, json, ON_OFF);
    }

    private List<String> problemsOf(String json, Set<String> variations) {
        InvalidConfigException thrown =
                assertThrows(InvalidConfigException.class, () -> NewConfig.parse(parser, json, variations));
        return thrown.problems().stream().map(ConfigProblem::toString).toList();
    }

    // ---- what is kept ----

    @Test
    void aValidConfigKeepsItsSwitchAndItsOffVariation() {
        NewConfig config = parse(VALID);

        assertThat(config.enabled()).isTrue();
        assertThat(config.offVariationKey()).isEqualTo("off");
    }

    @Test
    void aDisabledConfigStaysDisabled() {
        NewConfig config = parse(VALID.replace("\"enabled\": true", "\"enabled\": false"));

        assertThat(config.enabled()).isFalse();
    }

    @Test
    void theRulesAreStoredAsAJsonArrayWithTheirDescriptions() {
        JsonNode rules = JSON.readTree(parse(VALID).rulesJson());

        assertThat(rules.isArray()).isTrue();
        assertThat(rules.size()).isEqualTo(1);
        assertThat(rules.get(0).get("id").asString()).isEqualTo("r1");
        assertThat(rules.get(0).get("description").asString()).isEqualTo("Pro users");
    }

    @Test
    void aConfigWithNoRulesStoresAnEmptyArray() {
        assertThat(parse(NO_RULES).rulesJson()).isEqualTo("[]");
    }

    @Test
    void theFallthroughIsStoredAsJson() {
        JsonNode fallthrough = JSON.readTree(parse(VALID).fallthroughJson());

        assertThat(fallthrough.size()).isEqualTo(1);
        assertThat(fallthrough.get("variation").asString()).isEqualTo("off");
    }

    @Test
    void aRolloutFallthroughIsStoredAsGiven() {
        String rollout = VALID.replace(
                "\"fallthrough\": {\"variation\": \"off\"}",
                "\"fallthrough\": {\"rollout\": {\"splits\": ["
                        + "{\"variation\": \"on\", \"weight\": 2500}, {\"variation\": \"off\", \"weight\": 7500}]}}");

        JsonNode splits = JSON.readTree(parse(rollout).fallthroughJson()).get("rollout").get("splits");

        assertThat(splits.size()).isEqualTo(2);
        assertThat(splits.get(0).get("variation").asString()).isEqualTo("on");
        assertThat(splits.get(0).get("weight").intValue()).isEqualTo(2500);
    }

    // ---- what is refused ----

    @Test
    void textThatIsNotJsonIsRefused() {
        assertThat(problemsOf("{ nope", ON_OFF)).containsExactly("$ is not valid JSON");
    }

    @Test
    void everyProblemIsReportedAtOnce() {
        assertThat(problemsOf("{}", ON_OFF))
                .containsExactly(
                        "$.enabled is required",
                        "$.offVariation is required",
                        "$.rules is required",
                        "$.fallthrough is required");
    }

    @Test
    void anOffVariationThatDoesNotExistIsRefused() {
        String json = VALID.replace("\"offVariation\": \"off\"", "\"offVariation\": \"maybe\"");

        assertThat(problemsOf(json, ON_OFF)).containsExactly("$.offVariation unknown variation 'maybe'");
    }

    @Test
    void unknownVariationsAreReportedWhereverTheyAre() {
        String json = VALID.replace("\"offVariation\": \"off\"", "\"offVariation\": \"maybe\"")
                .replace("\"serve\": {\"variation\": \"on\"}", "\"serve\": {\"variation\": \"nope\"}");

        assertThat(problemsOf(json, ON_OFF))
                .containsExactly(
                        "$.offVariation unknown variation 'maybe'",
                        "$.rules[0].serve.variation unknown variation 'nope'");
    }

    @Test
    void aFieldThatIsNotPartOfTheFormatIsRefused() {
        String json = VALID.replace("\"enabled\": true,", "\"enabled\": true, \"extra\": 1,");

        assertThat(problemsOf(json, ON_OFF)).containsExactly("$.extra unknown field");
    }

    // ---- the variations come from the flag ----

    @Test
    void aConfigMayUseTheVariationsOfItsFlag() {
        NewConfig config = NewConfig.parse(parser, COLOURS, Set.of("red", "blue"));

        assertThat(config.offVariationKey()).isEqualTo("red");
    }

    @Test
    void aConfigCannotUseVariationsOfAnotherFlag() {
        assertThat(problemsOf(COLOURS, ON_OFF))
                .containsExactly(
                        "$.offVariation unknown variation 'red'",
                        "$.rules[0].serve.variation unknown variation 'blue'",
                        "$.fallthrough.variation unknown variation 'red'");
    }
}