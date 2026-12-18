package io.github.ryzenix.postern.evaluation.config;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.ryzenix.postern.evaluation.operator.OperatorRegistry;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/** Tests the config rules through RuleParser.validate, so each test reads like a real JSON document. */
class RuleValidatorTest {

    private static final Set<String> VARIATIONS = Set.of("on", "off");

    private final RuleParser parser = new RuleParser(OperatorRegistry.standard());

    // ---- helpers that build small JSON documents ----

    private List<String> problems(String json) {
        return parser.validate(json, VARIATIONS).stream().map(ConfigProblem::toString).toList();
    }

    private List<String> paths(String json) {
        return parser.validate(json, VARIATIONS).stream().map(ConfigProblem::path).toList();
    }

    private static String config(String rules) {
        return """
                {"enabled": true, "offVariation": "off", "rules": [%s], "fallthrough": {"variation": "off"}}
                """.formatted(rules);
    }

    private static String ruleWith(String conditions) {
        return """
                {"id": "r1", "conditions": %s, "serve": {"variation": "on"}}""".formatted(conditions);
    }

    private static String leaf(String operator, String values) {
        return """
                {"attribute": "country", "operator": "%s", "values": %s}""".formatted(operator, values);
    }

    private static String group(String kind, String children) {
        return "{\"" + kind + "\": [" + children + "]}";
    }

    private static String copies(String text, int count) {
        return String.join(", ", Collections.nCopies(count, text));
    }

    private static String leafConfig(String operator, String values) {
        return config(ruleWith(leaf(operator, values)));
    }

    private static String numbers(int count) {
        return IntStream.rangeClosed(1, count).mapToObj(String::valueOf).collect(Collectors.joining(",", "[", "]"));
    }

    // ---- a valid config, and the basic shape rules ----

    @Test
    void theExampleFromThePlanHasNoProblems() {
        assertThat(problems(ExampleConfig.JSON)).isEmpty();
    }

    @Test
    void aConfigWithNoRulesIsValid() {
        assertThat(problems(config(""))).isEmpty();
    }

    @Test
    void rejectsUnknownFieldsAtEveryLevel() {
        String json = """
                {"colour": 1, "enabled": true, "offVariation": "off",
                 "rules": [{"id": "r1", "colour": 1,
                            "conditions": {"attribute": "country", "operator": "EQUALS", "values": ["IN"], "colour": 1},
                            "serve": {"variation": "on", "colour": 1}}],
                 "fallthrough": {"variation": "off"}}
                """;

        assertThat(paths(json)).containsExactlyInAnyOrder(
                "$.colour", "$.rules[0].colour", "$.rules[0].conditions.colour", "$.rules[0].serve.colour");
    }

    @Test
    void reportsMissingRequiredFields() {
        assertThat(paths("{}")).containsExactly("$.enabled", "$.offVariation", "$.rules", "$.fallthrough");
    }

    @Test
    void reportsWrongTypes() {
        String json = "{\"enabled\": \"yes\", \"offVariation\": 5, \"rules\": {}, \"fallthrough\": []}";

        assertThat(paths(json)).containsExactly("$.enabled", "$.offVariation", "$.rules", "$.fallthrough");
    }

    @Test
    void theTopLevelMustBeAnObject() {
        assertThat(paths("[]")).containsExactly("$");
        assertThat(paths("null")).containsExactly("$");
        assertThat(paths("5")).containsExactly("$");
    }

    // ---- operators ----

    @Test
    void rejectsAnUnknownOperator() {
        List<String> found = problems(leafConfig("EQUAL", "[\"IN\"]"));

        assertThat(found).hasSize(1);
        assertThat(found.toString()).contains("$.rules[0].conditions.operator unknown operator 'EQUAL'");
    }

    @Test
    void operatorNamesAreCaseSensitive() {
        assertThat(problems(leafConfig("equals", "[\"IN\"]")).toString()).contains("unknown operator 'equals'");
    }

    // ---- the limits ----

    @Test
    void acceptsTwentyRules() {
        assertThat(problems(config(rules(20)))).isEmpty();
    }

    @Test
    void rejectsTwentyOneRules() {
        assertThat(problems(config(rules(21))))
                .containsExactly("$.rules at most 20 rules are allowed but there are 21");
    }

    @Test
    void acceptsFiftyConditionsInOneRule() {
        String conditions = group("all", copies(leaf("EQUALS", "[\"IN\"]"), 50));

        assertThat(problems(config(ruleWith(conditions)))).isEmpty();
    }

    @Test
    void rejectsFiftyOneConditionsInOneRule() {
        String conditions = group("all", copies(leaf("EQUALS", "[\"IN\"]"), 51));

        assertThat(problems(config(ruleWith(conditions))))
                .containsExactly("$.rules[0].conditions a rule can have at most 50 conditions but this one has 51");
    }

    @Test
    void acceptsOneHundredValuesInOneCondition() {
        assertThat(problems(leafConfig("IN", numbers(100)))).isEmpty();
    }

    @Test
    void rejectsOneHundredAndOneValuesInOneCondition() {
        assertThat(problems(leafConfig("IN", numbers(101))))
                .containsExactly("$.rules[0].conditions.values at most 100 values are allowed but there are 101");
    }

    @Test
    void acceptsGroupsNestedThreeLevelsDeep() {
        String conditions = group("all", group("any", group("all", leaf("EQUALS", "[\"IN\"]"))));

        assertThat(problems(config(ruleWith(conditions)))).isEmpty();
    }

    @Test
    void rejectsGroupsNestedFourLevelsDeep() {
        String conditions = group("all", group("any", group("all", group("any", leaf("EQUALS", "[\"IN\"]")))));

        assertThat(paths(config(ruleWith(conditions)))).containsExactly("$.rules[0].conditions.all[0].any[0].all[0]");
        assertThat(problems(config(ruleWith(conditions))).toString()).contains("nesting is too deep");
    }

    // ---- conditions ----

    @Test
    void rejectsAnEmptyGroup() {
        assertThat(problems(config(ruleWith(group("all", "")))))
                .containsExactly("$.rules[0].conditions.all must contain at least one condition");
    }

    @Test
    void rejectsAGroupWithBothAllAndAny() {
        String conditions = "{\"all\": [" + leaf("EQUALS", "[\"IN\"]") + "], \"any\": [" + leaf("EQUALS", "[\"IN\"]") + "]}";

        assertThat(problems(config(ruleWith(conditions))))
                .containsExactly("$.rules[0].conditions must contain exactly one of 'all' or 'any', not both");
    }

    @Test
    void rejectsAConditionThatIsNeitherAGroupNorAComparison() {
        assertThat(problems(config(ruleWith("{}"))).toString()).contains("$.rules[0].conditions must be an 'all' group");
    }

    @Test
    void rejectsDuplicateRuleIds() {
        assertThat(problems(config(ruleWith(leaf("EQUALS", "[\"IN\"]")) + "," + ruleWith(leaf("EQUALS", "[\"IN\"]")))))
                .containsExactly("$.rules[1].id duplicate rule id 'r1'");
    }

    @Test
    void negateMustBeTrueOrFalse() {
        String conditions = "{\"attribute\": \"country\", \"operator\": \"EQUALS\", \"values\": [\"IN\"], \"negate\": \"yes\"}";

        assertThat(problems(config(ruleWith(conditions))))
                .containsExactly("$.rules[0].conditions.negate must be true or false");
    }

    @Test
    void attributeMustNotBeBlank() {
        String conditions = "{\"attribute\": \"\", \"operator\": \"EQUALS\", \"values\": [\"IN\"]}";

        assertThat(problems(config(ruleWith(conditions))))
                .containsExactly("$.rules[0].conditions.attribute must not be blank");
    }

    // ---- values ----

    @Test
    void valuesMustBeOfTheKindTheOperatorNeeds() {
        String conditions = group("all",
                leaf("GT", "[\"abc\"]") + ", " + leaf("CONTAINS", "[5]") + ", " + leaf("EQUALS", "[true]"));

        List<String> found = problems(config(ruleWith(conditions)));

        assertThat(found).containsExactly(
                "$.rules[0].conditions.all[0].values[0] operator GT needs number values",
                "$.rules[0].conditions.all[1].values[0] operator CONTAINS needs string values");
    }

    @Test
    void singleValueOperatorsNeedExactlyOneValue() {
        String conditions = group("all",
                leaf("EQUALS", "[\"a\", \"b\"]") + ", " + leaf("IN", "[\"a\", \"b\"]") + ", " + leaf("GTE", "[1, 2]"));

        assertThat(problems(config(ruleWith(conditions)))).containsExactly(
                "$.rules[0].conditions.all[0].values operator EQUALS takes exactly one value but there are 2",
                "$.rules[0].conditions.all[2].values operator GTE takes exactly one value but there are 2");
    }

    @Test
    void aConditionNeedsAtLeastOneValue() {
        assertThat(problems(leafConfig("IN", "[]")))
                .containsExactly("$.rules[0].conditions.values must contain at least one value");
    }

    @Test
    void nullAndNestedValuesAreRejected() {
        String conditions = group("all", leaf("IN", "[null]") + ", " + leaf("IN", "[[1]]"));

        assertThat(problems(config(ruleWith(conditions)))).containsExactly(
                "$.rules[0].conditions.all[0].values[0] must not be null",
                "$.rules[0].conditions.all[1].values[0] must be a string, number or boolean");
    }

    @Test
    void semverValuesMustBeValidVersions() {
        assertThat(problems(leafConfig("SEMVER_GTE", "[\"2.1.0\"]"))).isEmpty();
        assertThat(problems(leafConfig("SEMVER_GTE", "[\"not-a-version\"]")).toString())
                .contains("$.rules[0].conditions.values[0] is not a valid semantic version");
    }

    // ---- serve and rollouts ----

    @Test
    void rejectsUnknownVariations() {
        String json = """
                {"enabled": true, "offVariation": "gone",
                 "rules": [{"id": "r1", "conditions": %s, "serve": {"variation": "missing"}}],
                 "fallthrough": {"rollout": {"splits": [
                     {"variation": "on", "weight": 5000}, {"variation": "absent", "weight": 5000}]}}}
                """.formatted(leaf("EQUALS", "[\"IN\"]"));

        assertThat(problems(json)).containsExactly(
                "$.offVariation unknown variation 'gone'",
                "$.rules[0].serve.variation unknown variation 'missing'",
                "$.fallthrough.rollout.splits[1].variation unknown variation 'absent'");
    }

    @Test
    void rolloutWeightsMustTotalTenThousand() {
        String json = """
                {"enabled": true, "offVariation": "off", "rules": [],
                 "fallthrough": {"rollout": {"splits": [
                     {"variation": "on", "weight": 5000}, {"variation": "off", "weight": 4000}]}}}
                """;

        assertThat(problems(json))
                .containsExactly("$.fallthrough.rollout.splits weights must add up to 10000 but add up to 9000");
    }

    @Test
    void weightsMustBeWholeNumbersInRange() {
        String json = """
                {"enabled": true, "offVariation": "off", "rules": [],
                 "fallthrough": {"rollout": {"splits": [
                     {"variation": "on", "weight": 2000.5},
                     {"variation": "off", "weight": -1},
                     {"variation": "on", "weight": 10001}]}}}
                """;

        assertThat(paths(json)).containsExactly(
                "$.fallthrough.rollout.splits[0].weight",
                "$.fallthrough.rollout.splits[1].weight",
                "$.fallthrough.rollout.splits[2].weight");
    }

    @Test
    void serveNeedsExactlyOneOfVariationOrRollout() {
        String json = """
                {"enabled": true, "offVariation": "off",
                 "rules": [{"id": "r1", "conditions": %s, "serve": {}}],
                 "fallthrough": {"variation": "on",
                                 "rollout": {"splits": [{"variation": "on", "weight": 10000}]}}}
                """.formatted(leaf("EQUALS", "[\"IN\"]"));

        assertThat(paths(json)).containsExactly("$.rules[0].serve", "$.fallthrough");
    }

    // ---- reporting ----

    @Test
    void reportsEveryProblemAtOnce() {
        String json = """
                {"enabled": "yes", "offVariation": "nope",
                 "rules": [{"id": "r1", "conditions": %s, "serve": {}}],
                 "fallthrough": {"variation": "off"}}
                """.formatted(leaf("NOPE", "[\"IN\"]"));

        assertThat(paths(json)).containsExactly(
                "$.enabled", "$.offVariation", "$.rules[0].conditions.operator", "$.rules[0].serve");
    }

    @Test
    void stopsCollectingAfterOneHundredProblems() {
        String manyEmptyRules = copies("{}", 40);

        assertThat(parser.validate(config(manyEmptyRules), VARIATIONS)).hasSize(100);
    }

    private static String rules(int count) {
        return IntStream.range(0, count)
                .mapToObj(i -> """
                        {"id": "r%d", "conditions": %s, "serve": {"variation": "on"}}""".formatted(i, leaf("EQUALS", "[\"IN\"]")))
                .collect(Collectors.joining(","));
    }
}