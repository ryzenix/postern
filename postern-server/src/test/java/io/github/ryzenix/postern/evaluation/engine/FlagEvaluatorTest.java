package io.github.ryzenix.postern.evaluation.engine;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

import io.github.ryzenix.postern.evaluation.bucket.Murmur3Bucketer;
import io.github.ryzenix.postern.evaluation.condition.Condition;
import io.github.ryzenix.postern.evaluation.model.EvaluationContext;
import io.github.ryzenix.postern.evaluation.model.EvaluationResult;
import io.github.ryzenix.postern.evaluation.model.FixedServe;
import io.github.ryzenix.postern.evaluation.model.FlagDefinition;
import io.github.ryzenix.postern.evaluation.model.Reason;
import io.github.ryzenix.postern.evaluation.model.RolloutServe;
import io.github.ryzenix.postern.evaluation.model.Rule;
import io.github.ryzenix.postern.evaluation.model.Serve;
import io.github.ryzenix.postern.evaluation.model.Split;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class FlagEvaluatorTest {

    private static final Condition ALWAYS = context -> true;
    private static final Condition NEVER = context -> false;
    private static final Map<String, Object> VARIATIONS =
            Map.of("on", true, "off", false, "blue", "blue", "green", "green");

    /** A bucketer that ignores its input, so rule logic can be tested without a real hash. */
    private final FlagEvaluator evaluator = new FlagEvaluator((flagKey, contextKey) -> 0);

    private static FlagDefinition flag(boolean enabled, List<Rule> rules, Serve fallthrough) {
        return new FlagDefinition("checkout-v2", enabled, VARIATIONS, "off", rules, fallthrough);
    }

    private static Rule rule(String id, Condition condition, Serve serve) {
        return new Rule(id, condition, serve);
    }

    private static Serve fixed(String variationKey) {
        return new FixedServe(variationKey);
    }

    private static Serve blueGreen(int blueWeight, int greenWeight) {
        return new RolloutServe(List.of(new Split("blue", blueWeight), new Split("green", greenWeight)));
    }

    private static EvaluationContext user(String key) {
        return EvaluationContext.of(key);
    }

    // ---- step 1: flag off ----

    @Test
    void disabledFlag_servesTheOffVariation_withoutLookingAtTheRules() {
        Condition mustNotRun = context -> {
            throw new AssertionError("rules must not be consulted when the flag is off");
        };
        FlagDefinition flag = flag(false, List.of(rule("r1", mustNotRun, fixed("on"))), fixed("on"));

        EvaluationResult result = evaluator.evaluate(flag, user("user-1"));

        assertThat(result.variationKey()).isEqualTo("off");
        assertThat(result.value()).isEqualTo(false);
        assertThat(result.reason()).isEqualTo(new Reason.Off());
    }

    // ---- step 2: rules ----

    @Test
    void firstMatchingRuleWins() {
        FlagDefinition flag = flag(true,
                List.of(rule("r1", ALWAYS, fixed("blue")), rule("r2", ALWAYS, fixed("green"))),
                fixed("on"));

        EvaluationResult result = evaluator.evaluate(flag, user("user-1"));

        assertThat(result.variationKey()).isEqualTo("blue");
        assertThat(result.reason()).isEqualTo(new Reason.RuleMatch("r1"));
    }

    @Test
    void rulesThatDoNotMatchAreSkipped() {
        FlagDefinition flag = flag(true,
                List.of(rule("r1", NEVER, fixed("blue")), rule("r2", ALWAYS, fixed("green"))),
                fixed("on"));

        EvaluationResult result = evaluator.evaluate(flag, user("user-1"));

        assertThat(result.variationKey()).isEqualTo("green");
        assertThat(result.reason()).isEqualTo(new Reason.RuleMatch("r2"));
    }

    // ---- step 3: fallthrough ----

    @Test
    void whenNoRuleMatches_theFallthroughIsServed() {
        FlagDefinition flag = flag(true, List.of(rule("r1", NEVER, fixed("blue"))), fixed("on"));

        EvaluationResult result = evaluator.evaluate(flag, user("user-1"));

        assertThat(result.variationKey()).isEqualTo("on");
        assertThat(result.value()).isEqualTo(true);
        assertThat(result.reason()).isEqualTo(new Reason.Fallthrough());
    }

    @Test
    void aFlagWithNoRulesServesTheFallthrough() {
        EvaluationResult result = evaluator.evaluate(flag(true, List.of(), fixed("on")), user("user-1"));

        assertThat(result.reason()).isEqualTo(new Reason.Fallthrough());
    }

    // ---- percentage rollouts ----

    @ParameterizedTest(name = "bucket {0} gets {1}")
    @CsvSource({"0, blue", "2499, blue", "2500, green", "9999, green"})
    void aRolloutFallthrough_followsTheBucket(int bucket, String expectedVariation) {
        FlagEvaluator fixedBucket = new FlagEvaluator((flagKey, contextKey) -> bucket);

        EvaluationResult result = fixedBucket.evaluate(flag(true, List.of(), blueGreen(2_500, 7_500)), user("user-1"));

        assertThat(result.variationKey()).isEqualTo(expectedVariation);
        assertThat(result.reason()).isEqualTo(new Reason.Fallthrough());
    }

    @Test
    void aRolloutInsideARule_followsTheBucket_andReportsTheRule() {
        FlagEvaluator fixedBucket = new FlagEvaluator((flagKey, contextKey) -> 9_000);
        FlagDefinition flag = flag(true, List.of(rule("beta", ALWAYS, blueGreen(5_000, 5_000))), fixed("on"));

        EvaluationResult result = fixedBucket.evaluate(flag, user("user-1"));

        assertThat(result.variationKey()).isEqualTo("green");
        assertThat(result.reason()).isEqualTo(new Reason.RuleMatch("beta"));
    }

    @Test
    void theBucketerIsAskedAboutTheFlagKeyAndTheUserKey() {
        List<String> asked = new ArrayList<>();
        FlagEvaluator recording = new FlagEvaluator((flagKey, contextKey) -> {
            asked.add(flagKey + "|" + contextKey);
            return 0;
        });

        recording.evaluate(flag(true, List.of(), blueGreen(5_000, 5_000)), user("user-1"));

        assertThat(asked).containsExactly("checkout-v2|user-1");
    }

    @Test
    void withTheRealHash_aFiftyFiftyRolloutSplitsUsersAsTheGoldenBucketsPredict() {
        // golden buckets for flag checkout-v2: user-1 = 9361, user-2 = 5636, user-3 = 3574
        FlagEvaluator real = new FlagEvaluator(new Murmur3Bucketer());
        FlagDefinition half = flag(true, List.of(), blueGreen(5_000, 5_000));

        assertThat(real.evaluate(half, user("user-1")).variationKey()).isEqualTo("green");
        assertThat(real.evaluate(half, user("user-2")).variationKey()).isEqualTo("green");
        assertThat(real.evaluate(half, user("user-3")).variationKey()).isEqualTo("blue");
    }

    // ---- general properties ----

    @Test
    void evaluatingTwiceGivesTheSameResult() {
        FlagEvaluator real = new FlagEvaluator(new Murmur3Bucketer());
        FlagDefinition half = flag(true, List.of(), blueGreen(5_000, 5_000));

        assertThat(real.evaluate(half, user("user-1"))).isEqualTo(real.evaluate(half, user("user-1")));
    }

    @Test
    void rejectsNulls() {
        FlagDefinition flag = flag(true, List.of(), fixed("on"));

        assertThatNullPointerException().isThrownBy(() -> evaluator.evaluate(null, user("user-1")));
        assertThatNullPointerException().isThrownBy(() -> evaluator.evaluate(flag, null));
        assertThatNullPointerException().isThrownBy(() -> new FlagEvaluator(null));
    }
}