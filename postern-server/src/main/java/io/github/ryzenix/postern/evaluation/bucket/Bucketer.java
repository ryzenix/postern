package io.github.ryzenix.postern.evaluation.bucket;

/**
 * Turns a (flag, user) pair into a stable bucket number from 0 to 9,999.
 *
 * <p>This is an interface so that tests of the evaluator can plug in a fixed
 * bucket instead of depending on a real hash.
 */
@FunctionalInterface
public interface Bucketer {

    /** Number of buckets. A bucket is a whole number from 0 up to, but not including, this. */
    int BUCKET_COUNT = 10_000;

    /**
     * @param flagKey    the key of the flag being evaluated
     * @param contextKey the key of the user (or other subject) being evaluated
     * @return a bucket in the range 0 to {@link #BUCKET_COUNT} - 1; the same inputs always give the same bucket
     */
    int bucket(String flagKey, String contextKey);
}