package io.github.ryzenix.postern.evaluation.config;

import io.github.ryzenix.postern.evaluation.condition.AllOf;
import io.github.ryzenix.postern.evaluation.condition.AnyOf;
import io.github.ryzenix.postern.evaluation.condition.AttributeCondition;
import io.github.ryzenix.postern.evaluation.condition.Condition;
import io.github.ryzenix.postern.evaluation.model.FixedServe;
import io.github.ryzenix.postern.evaluation.model.RolloutServe;
import io.github.ryzenix.postern.evaluation.model.Rule;
import io.github.ryzenix.postern.evaluation.model.Serve;
import io.github.ryzenix.postern.evaluation.model.Split;
import io.github.ryzenix.postern.evaluation.operator.OperatorRegistry;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

/**
 * Turns the JSON text of a flag config into domain objects, or says exactly what is wrong with it.
 *
 * <p>Three stages: check the size (at most 64 KB), read the JSON into plain maps and lists, then have
 * {@link RuleValidator} check everything. Only a document with no problems is turned into
 * {@link FlagConfig}, so building the objects cannot fail halfway.
 */
public final class RuleParser {

    /** 64 KB, counted in bytes of UTF-8. */
    public static final int MAX_CONFIG_BYTES = 64 * 1024;

    // A JsonMapper is immutable and thread-safe, so one shared instance is fine.
    private static final JsonMapper MAPPER =
            JsonMapper.builder().enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS).build();

    private final OperatorRegistry operators;
    private final RuleValidator validator;

    public RuleParser(OperatorRegistry operators) {
        this.operators = Objects.requireNonNull(operators, "operators");
        this.validator = new RuleValidator(operators);
    }

    /** Every problem with the config, or an empty list if it is valid. */
    public List<ConfigProblem> validate(String json, Set<String> variationKeys) {
        return check(json, variationKeys).problems();
    }

    /**
     * @throws InvalidConfigException carrying every problem, if the config is not valid
     */
    public FlagConfig parse(String json, Set<String> variationKeys) {
        Checked checked = check(json, variationKeys);
        if (!checked.problems().isEmpty()) {
            throw new InvalidConfigException(checked.problems());
        }
        return build(checked.document());
    }

    private record Checked(Object document, List<ConfigProblem> problems) {}

    private Checked check(String json, Set<String> variationKeys) {
        Objects.requireNonNull(json, "json");
        Objects.requireNonNull(variationKeys, "variationKeys");

        if (json.getBytes(StandardCharsets.UTF_8).length > MAX_CONFIG_BYTES) {
            return new Checked(null, List.of(new ConfigProblem("$", "the config is larger than 64 KB")));
        }
        Object document;
        try {
            document = readDocument(json);
        } catch (RuntimeException e) { // Jackson reports bad JSON with an unchecked exception
            return new Checked(null, List.of(new ConfigProblem("$", "is not valid JSON")));
        }
        return new Checked(document, validator.validate(document, variationKeys));
    }

    /** Reads JSON into Maps, Lists, Strings, Numbers and Booleans. */
    private static Object readDocument(String json) {
        return MAPPER.readValue(json, Object.class);
    }

    // ---- building domain objects from a document that has already been validated ----

    @SuppressWarnings("unchecked")
    private FlagConfig build(Object document) {
        Map<String, Object> config = (Map<String, Object>) document;
        List<Rule> rules = new ArrayList<>();
        for (Object node : (List<Object>) config.get("rules")) {
            Map<String, Object> rule = (Map<String, Object>) node;
            rules.add(new Rule((String) rule.get("id"), condition(rule.get("conditions")), serve(rule.get("serve"))));
        }
        return new FlagConfig(
                (Boolean) config.get("enabled"),
                (String) config.get("offVariation"),
                rules,
                serve(config.get("fallthrough")));
    }

    @SuppressWarnings("unchecked")
    private Condition condition(Object node) {
        Map<String, Object> map = (Map<String, Object>) node;
        if (map.containsKey("all")) {
            return new AllOf(conditions((List<Object>) map.get("all")));
        }
        if (map.containsKey("any")) {
            return new AnyOf(conditions((List<Object>) map.get("any")));
        }
        return new AttributeCondition(
                (String) map.get("attribute"),
                operators.find((String) map.get("operator")).orElseThrow(),
                (List<Object>) map.get("values"),
                Boolean.TRUE.equals(map.get("negate")));
    }

    private List<Condition> conditions(List<Object> nodes) {
        List<Condition> conditions = new ArrayList<>();
        for (Object node : nodes) {
            conditions.add(condition(node));
        }
        return conditions;
    }

    @SuppressWarnings("unchecked")
    private static Serve serve(Object node) {
        Map<String, Object> map = (Map<String, Object>) node;
        if (map.containsKey("variation")) {
            return new FixedServe((String) map.get("variation"));
        }
        Map<String, Object> rollout = (Map<String, Object>) map.get("rollout");
        List<Split> splits = new ArrayList<>();
        for (Object splitNode : (List<Object>) rollout.get("splits")) {
            Map<String, Object> split = (Map<String, Object>) splitNode;
            splits.add(new Split((String) split.get("variation"), ((Number) split.get("weight")).intValue()));
        }
        return new RolloutServe(splits);
    }
}