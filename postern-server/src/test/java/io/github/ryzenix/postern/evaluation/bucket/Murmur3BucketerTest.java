package io.github.ryzenix.postern.evaluation.bucket;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class Murmur3BucketerTest {

    private final Murmur3Bucketer bucketer = new Murmur3Bucketer();

    // ---- the hash function, checked against published and independently computed values ----

    @ParameterizedTest(name = "hash32(\"{0}\") = {1}")
    @CsvSource({
            "'', 00000000",
            "hello, 248bfa47",
            "'The quick brown fox jumps over the lazy dog', 2e4ff723",
            // lengths 1 to 5 exercise every tail case (0, 1, 2 and 3 leftover bytes)
            "a, 3c2569b2",
            "ab, 9bbfd75f",
            "abc, b3dd93fa",
            "abcd, 43ed676a",
            "abcde, e89b9af6"
    })
    void hash32_matchesReferenceVectors(String input, String expectedHex) {
        int hash = Murmur3Bucketer.hash32(input.getBytes(StandardCharsets.UTF_8), 0);
        assertThat(String.format("%08x", hash)).isEqualTo(expectedHex);
    }

    @Test
    void hash32_withSeedOne_matchesReferenceVector() {
        int hash = Murmur3Bucketer.hash32(new byte[0], 1);
        assertThat(String.format("%08x", hash)).isEqualTo("514e28b7");
    }

    // ---- golden buckets: these numbers must NEVER change, or users get re-shuffled ----

    @ParameterizedTest(name = "bucket({0}, {1}) = {2}")
    @CsvSource({
            "checkout-v2, user-1, 9361",
            "checkout-v2, user-2, 5636",
            "checkout-v2, user-3, 3574",
            "new-banner, user-1, 3335",
            "new-banner, alice@example.com, 4097",
            "dark-mode, 42, 8303",
            "a, b, 2131",
            "flag, ключ-😀, 2323",
            "flag, é, 3631"
    })
    void bucket_matchesGoldenVectors(String flagKey, String contextKey, int expected) {
        assertThat(bucketer.bucket(flagKey, contextKey)).isEqualTo(expected);
    }

    // ---- properties ----

    @Test
    void bucket_isDeterministic() {
        int first = bucketer.bucket("checkout-v2", "user-1");
        assertThat(bucketer.bucket("checkout-v2", "user-1")).isEqualTo(first);
        assertThat(new Murmur3Bucketer().bucket("checkout-v2", "user-1")).isEqualTo(first);
    }

    @Test
    void bucket_isAlwaysInRange() {
        for (int i = 0; i < 20_000; i++) {
            assertThat(bucketer.bucket("some-flag", "user-" + i)).isBetween(0, 9_999);
        }
    }

    @Test
    void bucket_dependsOnTheFlagKey() {
        int sameBucket = 0;
        for (int i = 0; i < 1_000; i++) {
            if (bucketer.bucket("checkout-v2", "user-" + i) == bucketer.bucket("new-banner", "user-" + i)) {
                sameBucket++;
            }
        }
        // By pure chance about 1 user in 10,000 would match; 10 in 1,000 would mean the flag key is ignored.
        assertThat(sameBucket).isLessThan(10);
    }

    @Test
    void bucket_spreadsUsersEvenlyAcrossTenBands() {
        int[] perBand = new int[10];
        for (int i = 0; i < 100_000; i++) {
            perBand[bucketer.bucket("checkout-v2", "user-" + i) / 1_000]++;
        }
        // Ideal is 10,000 per band; the allowed range is about five standard deviations wide.
        for (int count : perBand) {
            assertThat(count).isBetween(9_500, 10_500);
        }
    }

    @Test
    void bucket_rejectsNullKeys() {
        assertThatNullPointerException().isThrownBy(() -> bucketer.bucket(null, "user-1"));
        assertThatNullPointerException().isThrownBy(() -> bucketer.bucket("checkout-v2", null));
    }
}