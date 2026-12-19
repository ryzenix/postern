package io.github.ryzenix.postern.benchmark;

import io.github.ryzenix.postern.evaluation.bucket.Murmur3Bucketer;
import io.github.ryzenix.postern.evaluation.config.RuleParser;
import io.github.ryzenix.postern.evaluation.engine.FlagEvaluator;
import io.github.ryzenix.postern.evaluation.model.EvaluationContext;
import io.github.ryzenix.postern.evaluation.model.EvaluationResult;
import io.github.ryzenix.postern.evaluation.model.FlagDefinition;
import io.github.ryzenix.postern.evaluation.operator.OperatorRegistry;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.BenchmarkMode;
import org.openjdk.jmh.annotations.Fork;
import org.openjdk.jmh.annotations.Measurement;
import org.openjdk.jmh.annotations.Mode;
import org.openjdk.jmh.annotations.OutputTimeUnit;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.annotations.Warmup;

/**
 * How long does one flag evaluation take? Four cases, from cheapest to most expensive.
 * The plan's target is at most 20 microseconds (20,000 nanoseconds) for a typical flag.
 *
 * <p>Run it with the command in docs/benchmarks/README.md. Results depend on the machine,
 * so compare numbers only with ones taken on the same machine.
 */
@State(Scope.Benchmark)
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.NANOSECONDS)
@Warmup(iterations = 3, time = 1)
@Measurement(iterations = 5, time = 1)
@Fork(1)
public class EvaluatorBenchmark {

    private static final Map<String, Object> VALUES = Map.of("on", true, "off", false);
    private static final Set<String> VARIATIONS = Set.of("on", "off");

    /** No rules: just a 50/50 rollout, so the cost is the hash plus picking a split. */
    private static final String ROLLOUT_ONLY_CONFIG = """
            {"enabled": true, "offVariation": "off", "rules": [],
             "fallthrough": {"rollout": {"splits": [
                 {"variation": "on", "weight": 5000}, {"variation": "off", "weight": 5000}]}}}
            """;

    /** The example flag from the project plan: two rules, a semver comparison and a rollout. */
    private static final String TYPICAL_CONFIG = """
            {"enabled": true, "offVariation": "off",
             "rules": [
               {"id": "r1", "conditions": {"all": [
                  {"attribute": "country", "operator": "IN", "values": ["IN"]},
                  {"attribute": "plan", "operator": "EQUALS", "values": ["pro"]}]},
                "serve": {"variation": "on"}},
               {"id": "r2", "conditions": {"all": [
                  {"attribute": "appVersion", "operator": "SEMVER_GTE", "values": ["2.1.0"]}]},
                "serve": {"rollout": {"splits": [
                  {"variation": "on", "weight": 2000}, {"variation": "off", "weight": 8000}]}}}],
             "fallthrough": {"variation": "off"}}
            """;

    private final Murmur3Bucketer bucketer = new Murmur3Bucketer();
    private FlagEvaluator evaluator;
    private FlagDefinition rolloutOnly;
    private FlagDefinition typical;
    private FlagDefinition largest;
    private EvaluationContext rolloutUser;
    private EvaluationContext typicalUser;
    private EvaluationContext largestUser;

    @Setup
    public void setUp() {
        RuleParser parser = new RuleParser(OperatorRegistry.standard());
        evaluator = new FlagEvaluator(bucketer);
        rolloutOnly = parser.parse(ROLLOUT_ONLY_CONFIG, VARIATIONS).toDefinition("checkout-v2", VALUES);
        typical = parser.parse(TYPICAL_CONFIG, VARIATIONS).toDefinition("checkout-v2", VALUES);
        largest = parser.parse(largestAllowedConfig(), VARIATIONS).toDefinition("checkout-v2", VALUES);

        rolloutUser = EvaluationContext.of("user-12345");
        typicalUser = new EvaluationContext("user-8", Map.of("country", "US", "plan", "free", "appVersion", "2.3.1"));
        largestUser = new EvaluationContext("user-1", Map.of("country", "ZZ"));
    }

    /**
     * About as large as the 64 KB limit allows: 2 rules of 45 comparisons, each comparing the country with
     * 100 values. The user's country matches none of them, so every one of the 9,000 comparisons is made.
     * (On paper the limits allow 20 x 50 x 100 = 100,000, but that would not fit in 64 KB.)
     */
    static String largestAllowedConfig() {
        String values = IntStream.range(0, 100)
                .mapToObj(i -> "\"v%02d\"".formatted(i))
                .collect(Collectors.joining(",", "[", "]"));
        String leaf = "{\"attribute\": \"country\", \"operator\": \"IN\", \"values\": " + values + "}";
        String anyOf45 = "{\"any\": [" + String.join(",", java.util.Collections.nCopies(45, leaf)) + "]}";
        String rule1 = "{\"id\": \"r1\", \"conditions\": " + anyOf45 + ", \"serve\": {\"variation\": \"on\"}}";
        String rule2 = "{\"id\": \"r2\", \"conditions\": " + anyOf45 + ", \"serve\": {\"variation\": \"on\"}}";
        return "{\"enabled\": true, \"offVariation\": \"off\", \"rules\": [" + rule1 + "," + rule2
                + "], \"fallthrough\": {\"variation\": \"off\"}}";
    }

    /** Just the hash and modulo. */
    @Benchmark
    public int bucketOnly() {
        return bucketer.bucket("checkout-v2", "user-12345");
    }

    /** The whole chain for a flag with no rules, ending in a rollout. */
    @Benchmark
    public EvaluationResult rolloutOnlyFlag() {
        return evaluator.evaluate(rolloutOnly, rolloutUser);
    }

    /** The plan's example flag, for a user who fails rule 1 and lands in rule 2's rollout. */
    @Benchmark
    public EvaluationResult typicalFlag() {
        return evaluator.evaluate(typical, typicalUser);
    }

    /** The most expensive config the limits allow, for a user who matches nothing. */
    @Benchmark
    public EvaluationResult largestAllowedFlag() {
        return evaluator.evaluate(largest, largestUser);
    }
}