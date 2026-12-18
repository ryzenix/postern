package io.github.ryzenix.postern.evaluation.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.github.ryzenix.postern.evaluation.condition.AllOf;
import io.github.ryzenix.postern.evaluation.engine.FlagEvaluator;
import io.github.ryzenix.postern.evaluation.model.EvaluationContext;
import io.github.ryzenix.postern.evaluation.model.EvaluationResult;
import io.github.ryzenix.postern.evaluation.model.FixedServe;
import io.github.ryzenix.postern.evaluation.model.FlagDefinition;
import io.github.ryzenix.postern.evaluation.model.Reason;
import io.github.ryzenix.postern.evaluation.model.RolloutServe;
import io.github.ryzenix.postern.evaluation.model.Split;
import io.github.ryzenix.postern.evaluation.operator.OperatorRegistry;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class RuleParserTest {

    private static final Set<String> VARIATIONS = Set.of("on", "off");
    private static final Map<String, Object> VALUES = Map.of("on", true, "off", false);

    private final RuleParser parser = new RuleParser(OperatorRegistry.standard());

    private EvaluationResult evaluate(String json, int bucket, String userKey, Map<String, Object> attributes) {
        FlagDefinition flag = parser.parse(json, VARIATIONS).toDefinition("checkout-v2", VALUES);
        FlagEvaluator evaluator = new FlagEvaluator((flagKey, contextKey) -> bucket);
        return evaluator.evaluate(flag, new EvaluationContext(userKey, attributes));
    }

    // ---- building the domain objects ----

    @Test
    void parsesThePlanExample() {
        FlagConfig config = parser.parse(ExampleConfig.JSON, VARIATIONS);

        assertThat(config.enabled()).isTrue();
        assertThat(config.offVariationKey()).isEqualTo("off");
        assertThat(config.rules()).hasSize(2);
        assertThat(config.rules().get(0).id()).isEqualTo("r1");
        assertThat(config.rules().get(0).condition()).isInstanceOf(AllOf.class);
        assertThat(config.rules().get(1).id()).isEqualTo("r2");
        assertThat(config.rules().get(1).serve())
                .isEqualTo(new RolloutServe(List.of(new Split("on", 2_000), new Split("off", 8_000))));
        assertThat(config.fallthrough()).isEqualTo(new FixedServe("off"));
    }

    // ---- the parsed config behaves as the plan's worked examples say ----

    @Test
    void parsedRulesDecideTheWayThePlanDescribes() {
        Map<String, Object> user7 = Map.of("country", "IN", "plan", "pro");
        Map<String, Object> user9 = Map.of("country", "US", "appVersion", "1.9.0");

        EvaluationResult matchesR1 = evaluate(ExampleConfig.JSON, 0, "user-7", user7);
        EvaluationResult matchesNothing = evaluate(ExampleConfig.JSON, 0, "user-9", user9);
        EvaluationResult noAttributes = evaluate(ExampleConfig.JSON, 0, "user-10", Map.of());

        assertThat(matchesR1.variationKey()).isEqualTo("on");
        assertThat(matchesR1.reason()).isEqualTo(new Reason.RuleMatch("r1"));
        assertThat(matchesNothing.variationKey()).isEqualTo("off");
        assertThat(matchesNothing.reason()).isEqualTo(new Reason.Fallthrough());
        assertThat(noAttributes.variationKey()).isEqualTo("off");
        assertThat(noAttributes.reason()).isEqualTo(new Reason.Fallthrough());
    }

    @Test
    void parsedRolloutFollowsTheBucket() {
        Map<String, Object> user8 = Map.of("country", "US", "plan", "free", "appVersion", "2.3.1");

        EvaluationResult inside = evaluate(ExampleConfig.JSON, 1_999, "user-8", user8);
        EvaluationResult outside = evaluate(ExampleConfig.JSON, 2_000, "user-8", user8);

        assertThat(inside.variationKey()).isEqualTo("on");
        assertThat(inside.reason()).isEqualTo(new Reason.RuleMatch("r2"));
        assertThat(outside.variationKey()).isEqualTo("off");
        assertThat(outside.reason()).isEqualTo(new Reason.RuleMatch("r2"));
    }

    @Test
    void numbersReadFromJsonWorkWithTheNumberOperators() {
        String json = """
                {"enabled": true, "offVariation": "off",
                 "rules": [
                   {"id": "adults", "conditions": {"attribute": "age", "operator": "GTE", "values": [18]},
                    "serve": {"variation": "on"}},
                   {"id": "good", "conditions": {"attribute": "rating", "operator": "GTE", "values": [4.5]},
                    "serve": {"variation": "on"}}],
                 "fallthrough": {"variation": "off"}}
                """;

        assertThat(evaluate(json, 0, "u", Map.of("age", 20)).reason()).isEqualTo(new Reason.RuleMatch("adults"));
        assertThat(evaluate(json, 0, "u", Map.of("age", 17)).reason()).isEqualTo(new Reason.Fallthrough());
        assertThat(evaluate(json, 0, "u", Map.of("rating", 4.7)).reason()).isEqualTo(new Reason.RuleMatch("good"));
        assertThat(evaluate(json, 0, "u", Map.of("rating", 4.2)).reason()).isEqualTo(new Reason.Fallthrough());
    }

    @Test
    void negateFlipsAMatchButNeverAMissingAttribute() {
        String json = """
                {"enabled": true, "offVariation": "off",
                 "rules": [{"id": "not-free",
                            "conditions": {"attribute": "plan", "operator": "EQUALS", "values": ["free"], "negate": true},
                            "serve": {"variation": "on"}}],
                 "fallthrough": {"variation": "off"}}
                """;

        assertThat(evaluate(json, 0, "u", Map.of("plan", "pro")).reason()).isEqualTo(new Reason.RuleMatch("not-free"));
        assertThat(evaluate(json, 0, "u", Map.of("plan", "free")).reason()).isEqualTo(new Reason.Fallthrough());
        assertThat(evaluate(json, 0, "u", Map.of()).reason()).isEqualTo(new Reason.Fallthrough());
    }

    @Test
    void aDisabledConfigServesTheOffVariation() {
        String json = ExampleConfig.JSON.replace("\"enabled\": true", "\"enabled\": false");

        EvaluationResult result = evaluate(json, 0, "user-7", Map.of("country", "IN", "plan", "pro"));

        assertThat(result.variationKey()).isEqualTo("off");
        assertThat(result.reason()).isEqualTo(new Reason.Off());
    }

    // ---- rejecting bad input ----

    @Test
    void rejectsTextThatIsNotJson() {
        assertThat(parser.validate("{ not json", VARIATIONS).toString()).isEqualTo("[$ is not valid JSON]");
        assertThat(parser.validate("", VARIATIONS).toString()).isEqualTo("[$ is not valid JSON]");
    }

    @Test
    void rejectsTextAfterTheJsonDocument() {
        assertThat(parser.validate(ExampleConfig.JSON + " extra", VARIATIONS).toString())
                .isEqualTo("[$ is not valid JSON]");
    }

    @Test
    void rejectsAConfigOverSixtyFourKilobytes() {
        String tooBig = ExampleConfig.JSON + " ".repeat(70_000);

        assertThat(parser.validate(tooBig, VARIATIONS).toString()).isEqualTo("[$ the config is larger than 64 KB]");
    }

    @Test
    void acceptsAConfigExactlyAtTheSizeLimit() {
        int padding = RuleParser.MAX_CONFIG_BYTES - ExampleConfig.JSON.getBytes(StandardCharsets.UTF_8).length;
        String justRight = ExampleConfig.JSON + " ".repeat(padding);

        assertThat(parser.validate(justRight, VARIATIONS)).isEmpty();
    }

    @Test
    void parseThrowsAnExceptionThatCarriesEveryProblem() {
        InvalidConfigException thrown = assertThrows(InvalidConfigException.class, () -> parser.parse("{}", VARIATIONS));

        assertThat(thrown.problems()).hasSize(4);
        assertThat(thrown.getMessage()).isEqualTo("invalid flag config: $.enabled is required (and 3 more)");
    }
}