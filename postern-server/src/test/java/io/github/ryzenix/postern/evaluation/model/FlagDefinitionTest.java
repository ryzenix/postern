package io.github.ryzenix.postern.evaluation.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

import io.github.ryzenix.postern.evaluation.condition.Condition;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class FlagDefinitionTest {

    private static final Map<String, Object> VARIATIONS =
            Map.of("on", true, "off", false, "blue", "blue", "green", "green");
    private static final Condition ALWAYS = context -> true;

    private static Rule rule(String id, Serve serve) {
        return new Rule(id, ALWAYS, serve);
    }

    @Test
    void createsAConsistentFlag() {
        FlagDefinition flag = new FlagDefinition(
                "checkout-v2", true, VARIATIONS, "off",
                List.of(rule("r1", new FixedServe("blue"))), new FixedServe("on"));

        assertThat(flag.key()).isEqualTo("checkout-v2");
        assertThat(flag.value("on")).isEqualTo(true);
        assertThat(flag.value("blue")).isEqualTo("blue");
    }

    @Test
    void rejectsABlankKey() {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new FlagDefinition(" ", true, VARIATIONS, "off", List.of(), new FixedServe("on")))
                .withMessageContaining("key must not be blank");
    }

    @Test
    void rejectsNoVariations() {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new FlagDefinition("k", true, Map.of(), "off", List.of(), new FixedServe("on")))
                .withMessageContaining("at least one variation");
    }

    @Test
    void rejectsAnOffVariationThatIsNotDefined() {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new FlagDefinition("k", true, VARIATIONS, "missing", List.of(), new FixedServe("on")))
                .withMessageContaining("unknown variation 'missing'");
    }

    @Test
    void rejectsAFixedFallthroughThatIsNotDefined() {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new FlagDefinition("k", true, VARIATIONS, "off", List.of(), new FixedServe("nope")))
                .withMessageContaining("fallthrough uses unknown variation 'nope'");
    }

    @Test
    void rejectsARolloutSplitThatIsNotDefined() {
        Serve rollout = new RolloutServe(List.of(new Split("on", 5_000), new Split("nope", 5_000)));
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new FlagDefinition("k", true, VARIATIONS, "off", List.of(), rollout))
                .withMessageContaining("unknown variation 'nope'");
    }

    @Test
    void rejectsARuleThatServesAnUndefinedVariation() {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new FlagDefinition(
                        "k", true, VARIATIONS, "off",
                        List.of(rule("r1", new FixedServe("nope"))), new FixedServe("on")))
                .withMessageContaining("rule 'r1' uses unknown variation 'nope'");
    }

    @Test
    void rejectsDuplicateRuleIds() {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new FlagDefinition(
                        "k", true, VARIATIONS, "off",
                        List.of(rule("r1", new FixedServe("on")), rule("r1", new FixedServe("off"))),
                        new FixedServe("on")))
                .withMessageContaining("duplicate rule id: r1");
    }

    @Test
    void rejectsNullRules() {
        assertThatNullPointerException()
                .isThrownBy(() -> new FlagDefinition("k", true, VARIATIONS, "off", null, new FixedServe("on")));
    }

    @Test
    void keepsItsOwnCopiesOfTheVariationsAndRules() {
        Map<String, Object> variations = new HashMap<>(VARIATIONS);
        List<Rule> rules = new ArrayList<>(List.of(rule("r1", new FixedServe("on"))));
        FlagDefinition flag = new FlagDefinition("k", true, variations, "off", rules, new FixedServe("on"));

        variations.put("extra", 1);
        rules.clear();

        assertThat(flag.variations()).hasSize(4);
        assertThat(flag.rules()).hasSize(1);
    }
}