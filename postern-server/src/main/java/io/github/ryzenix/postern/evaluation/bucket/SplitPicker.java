package io.github.ryzenix.postern.evaluation.bucket;

import java.util.List;

/**
 * Picks which split of a percentage rollout a bucket falls into.
 *
 * <p>Splits are laid end to end in the order listed. With weights {@code [2500, 0, 7500]}
 * the buckets 0-2499 belong to split 0, nothing belongs to split 1, and 2500-9999 belong to split 2.
 */
public final class SplitPicker {

    private SplitPicker() {}

    /**
     * @param weights the split weights in basis points, in listed order; they must total 10,000
     * @param bucket  a bucket from 0 to 9,999
     * @return the index (position in {@code weights}) of the split that owns the bucket
     * @throws IllegalArgumentException if the bucket is out of range or the weights do not total 10,000
     */
    public static int pickIndex(List<Integer> weights, int bucket) {
        if (bucket < 0 || bucket >= Bucketer.BUCKET_COUNT) {
            throw new IllegalArgumentException(
                    "bucket must be between 0 and " + (Bucketer.BUCKET_COUNT - 1) + " but was " + bucket);
        }
        int total = 0;
        for (int weight : weights) {
            total += weight;
        }
        if (total != Bucketer.BUCKET_COUNT) {
            throw new IllegalArgumentException(
                    "weights must total " + Bucketer.BUCKET_COUNT + " but total " + total);
        }
        int upperBound = 0; // the first bucket that is NOT in the current split
        for (int i = 0; i < weights.size(); i++) {
            upperBound += weights.get(i);
            if (bucket < upperBound) {
                return i;
            }
        }
        throw new IllegalStateException("unreachable: weights total 10000 and bucket is below 10000");
    }
}