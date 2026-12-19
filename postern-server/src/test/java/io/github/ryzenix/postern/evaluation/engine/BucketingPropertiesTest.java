package io.github.ryzenix.postern.evaluation.engine;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.ryzenix.postern.evaluation.bucket.Murmur3Bucketer;
import io.github.ryzenix.postern.evaluation.bucket.SplitPicker;
import io.github.ryzenix.postern.evaluation.model.EvaluationContext;
import io.github.ryzenix.postern.evaluation.model.FlagDefinition;
import io.github.ryzenix.postern.evaluation.model.RolloutServe;
import io.github.ryzenix.postern.evaluation.model.Serve;
import io.github.ryzenix.postern.evaluation.model.Split;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/**
 * Property tests: instead of checking a few hand-picked examples, each test states a rule that must hold
 * for EVERY input and tries it on thousands of generated inputs.
 *
 * <p>All randomness comes from a fixed seed, so a failure can always be reproduced exactly.
 * The generated inputs are the same on every run and every machine.
 */
class BucketingPropertiesTest {

    private static final long SEED = 20_261_218L;
    private static final Map<String, Object> VALUES = Map.of("on", true, "off", false);

    private final Murmur3Bucketer bucketer = new Murmur3Bucketer();
    private final FlagEvaluator evaluator = new FlagEvaluator(bucketer);

    // ---- generators ----

    /** Any text, empty included, mixing ASCII, Latin-1, Chinese characters and emoji. */
    private static String randomText(Random random, int maxLength) {
        StringBuilder text = new StringBuilder();
        int length = random.nextInt(maxLength + 1);
        for (int i = 0; i < length; i++) {
            int codePoint = switch (random.nextInt(4)) {
                case 0 -> 0x20 + random.nextInt(0x5F);
                case 1 -> 0xA0 + random.nextInt(0x60);
                case 2 -> 0x4E00 + random.nextInt(0x500);
                default -> 0x1F600 + random.nextInt(0x50);
            };
            text.appendCodePoint(codePoint);
        }
        return text.toString();
    }

    /** Realistic, never-blank user keys. */
    private static List<String> randomUserKeys(Random random, int count) {
        return IntStream.range(0, count)
                .mapToObj(i -> new UUID(random.nextLong(), random.nextLong()).toString())
                .toList();
    }

    /** Weights that add up to 10,000, with 1 to 6 splits; some splits may have weight 0. */
    private static List<Integer> randomWeights(Random random) {
        int parts = 1 + random.nextInt(6);
        int[] cuts = new int[parts + 1];
        cuts[parts] = 10_000;
        for (int i = 1; i < parts; i++) {
            cuts[i] = random.nextInt(10_001);
        }
        Arrays.sort(cuts);
        List<Integer> weights = new ArrayList<>();
        for (int i = 0; i < parts; i++) {
            weights.add(cuts[i + 1] - cuts[i]);
        }
        return weights;
    }

    private static FlagDefinition rampedTo(String flagKey, int onWeight) {
        Serve rollout = new RolloutServe(List.of(new Split("on", onWeight), new Split("off", 10_000 - onWeight)));
        return new FlagDefinition(flagKey, true, VALUES, "off", List.of(), rollout);
    }

    private boolean isOn(FlagDefinition flag, String userKey) {
        return "on".equals(evaluator.evaluate(flag, EvaluationContext.of(userKey)).variationKey());
    }

    private Set<String> usersWithOn(String flagKey, int onWeight, List<String> users) {
        FlagDefinition flag = rampedTo(flagKey, onWeight);
        Set<String> on = new HashSet<>();
        for (String user : users) {
            if (isOn(flag, user)) {
                on.add(user);
            }
        }
        return on;
    }

    private int countOn(String flagKey, int onWeight, List<String> users) {
        FlagDefinition flag = rampedTo(flagKey, onWeight);
        int on = 0;
        for (String user : users) {
            if (isOn(flag, user)) {
                on++;
            }
        }
        return on;
    }

    // ---- properties of the bucket ----

    @Test
    void sameInputsAlwaysGiveTheSameBucket() {
        Random random = new Random(SEED);
        Murmur3Bucketer anotherInstance = new Murmur3Bucketer();

        for (int i = 0; i < 10_000; i++) {
            String flagKey = randomText(random, 30);
            String userKey = randomText(random, 40);
            int first = bucketer.bucket(flagKey, userKey);

            assertThat(bucketer.bucket(flagKey, userKey)).isEqualTo(first);
            // equal text held in different String objects must not matter
            assertThat(anotherInstance.bucket(String.valueOf(flagKey.toCharArray()), String.valueOf(userKey.toCharArray())))
                    .isEqualTo(first);
        }
    }

    @Test
    void everyBucketIsInRange() {
        Random random = new Random(SEED);
        int lowest = Integer.MAX_VALUE;
        int highest = Integer.MIN_VALUE;

        for (int i = 0; i < 100_000; i++) {
            int bucket = bucketer.bucket(randomText(random, 30), randomText(random, 40));
            lowest = Math.min(lowest, bucket);
            highest = Math.max(highest, bucket);
        }

        assertThat(lowest).isGreaterThanOrEqualTo(0);
        assertThat(highest).isLessThanOrEqualTo(9_999);
    }

    @Test
    void differentFlagsSelectUnrelatedUsers() {
        List<String> users = randomUserKeys(new Random(SEED), 100_000);
        FlagDefinition flagA = rampedTo("checkout-v2", 5_000);
        FlagDefinition flagB = rampedTo("new-banner", 5_000);

        int inBoth = 0;
        for (String user : users) {
            if (isOn(flagA, user) && isOn(flagB, user)) {
                inBoth++;
            }
        }

        // Unrelated 50% groups overlap on a quarter of the users. If the flag key were ignored, the
        // two groups would be identical and the overlap would be half of the users.
        double expected = users.size() * 0.25;
        double fiveSigma = 5 * Math.sqrt(users.size() * 0.25 * 0.75);
        assertThat(Math.abs(inBoth - expected)).isLessThanOrEqualTo(fiveSigma);
    }

    // ---- properties of rollouts ----

    @Test
    void rampingARolloutUpOnlyAddsUsers() {
        Random random = new Random(SEED);

        for (int flagNumber = 0; flagNumber < 10; flagNumber++) {
            String flagKey = "flag-" + random.nextInt(1_000_000);
            List<String> users = randomUserKeys(random, 1_000);
            Set<String> previous = Set.of();

            for (int onWeight = 0; onWeight <= 10_000; onWeight += 500) {
                Set<String> current = usersWithOn(flagKey, onWeight, users);

                // nobody who already had the feature loses it when the percentage goes up
                assertThat(current.containsAll(previous)).isTrue();
                previous = current;
            }
            assertThat(previous.size()).isEqualTo(users.size());
        }
    }

    @Test
    void aRolloutReachesRoughlyItsWeight() {
        List<String> users = randomUserKeys(new Random(SEED), 100_000);

        for (int weight : new int[] {100, 1_000, 2_500, 5_000, 9_000, 9_900}) {
            double p = weight / 10_000.0;
            double expected = users.size() * p;
            double fiveSigma = 5 * Math.sqrt(users.size() * p * (1 - p));

            int on = countOn("checkout-v2", weight, users);

            assertThat(Math.abs(on - expected)).isLessThanOrEqualTo(fiveSigma);
        }
    }

    @Test
    void aZeroWeightRolloutReachesNobodyAndAFullOneReachesEveryone() {
        List<String> users = randomUserKeys(new Random(SEED), 5_000);

        assertThat(countOn("checkout-v2", 0, users)).isEqualTo(0);
        assertThat(countOn("checkout-v2", 10_000, users)).isEqualTo(users.size());
    }

    @Test
    void everySplitOwnsExactlyAsManyBucketsAsItsWeight() {
        Random random = new Random(SEED);

        for (int round = 0; round < 200; round++) {
            List<Integer> weights = randomWeights(random);
            int[] owned = new int[weights.size()];

            for (int bucket = 0; bucket < 10_000; bucket++) {
                owned[SplitPicker.pickIndex(weights, bucket)]++;
            }

            for (int i = 0; i < weights.size(); i++) {
                assertThat(owned[i]).isEqualTo(weights.get(i));
            }
        }
    }
}