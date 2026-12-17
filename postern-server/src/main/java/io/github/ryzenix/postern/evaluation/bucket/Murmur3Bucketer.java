package io.github.ryzenix.postern.evaluation.bucket;

import java.nio.charset.StandardCharsets;
import java.util.Objects;

/**
 * The production {@link Bucketer}: MurmurHash3 (x86, 32-bit, seed 0) over the UTF-8 bytes of
 * {@code flagKey + ":" + contextKey}, read as an unsigned number, modulo 10,000.
 *
 * <p>Why these choices are fixed forever (see ADR 0005):
 * <ul>
 *   <li>The flag key is part of the input, so one user lands in unrelated buckets for different flags.</li>
 *   <li>The result does not depend on any rollout weights, so raising a rollout from 10% to 20%
 *       only adds users and never removes anyone who already had the feature.</li>
 *   <li>The algorithm and the seed can never change, or every user would be re-shuffled.</li>
 * </ul>
 *
 * <p>Flag keys must not contain a colon (the validator in T1.5 enforces this), otherwise
 * {@code ("a:b", "c")} and {@code ("a", "b:c")} would hash the same text.
 */
public final class Murmur3Bucketer implements Bucketer {

    private static final int SEED = 0;
    private static final int C1 = 0xcc9e2d51;
    private static final int C2 = 0x1b873593;

    @Override
    public int bucket(String flagKey, String contextKey) {
        Objects.requireNonNull(flagKey, "flagKey");
        Objects.requireNonNull(contextKey, "contextKey");
        byte[] input = (flagKey + ":" + contextKey).getBytes(StandardCharsets.UTF_8);
        // remainderUnsigned treats the 32 bits as 0..4,294,967,295 instead of a signed int.
        return Integer.remainderUnsigned(hash32(input, SEED), BUCKET_COUNT);
    }

    /** MurmurHash3_x86_32. Package-private so the tests can check it against published vectors. */
    static int hash32(byte[] data, int seed) {
        int h = seed;
        int blocks = data.length / 4;

        for (int i = 0; i < blocks; i++) {
            int offset = i * 4;
            int k = (data[offset] & 0xff)
                    | (data[offset + 1] & 0xff) << 8
                    | (data[offset + 2] & 0xff) << 16
                    | (data[offset + 3] & 0xff) << 24;
            k *= C1;
            k = Integer.rotateLeft(k, 15);
            k *= C2;
            h ^= k;
            h = Integer.rotateLeft(h, 13);
            h = h * 5 + 0xe6546b64;
        }

        int tailStart = blocks * 4;
        int remaining = data.length & 3;
        int k = 0;
        if (remaining == 3) {
            k ^= (data[tailStart + 2] & 0xff) << 16;
        }
        if (remaining >= 2) {
            k ^= (data[tailStart + 1] & 0xff) << 8;
        }
        if (remaining >= 1) {
            k ^= data[tailStart] & 0xff;
            k *= C1;
            k = Integer.rotateLeft(k, 15);
            k *= C2;
            h ^= k;
        }

        h ^= data.length;
        h ^= h >>> 16;
        h *= 0x85ebca6b;
        h ^= h >>> 13;
        h *= 0xc2b2ae35;
        h ^= h >>> 16;
        return h;
    }
}