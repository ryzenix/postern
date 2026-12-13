package io.github.ryzenix.postern.evaluation.model;

/** One slice of a rollout: a variation and its weight out of 10,000. */
public record Split(String variationKey, int weight) {

    public static final int TOTAL_WEIGHT = 10_000;

    public Split {
        Checks.requireText(variationKey, "variationKey");
        if (weight < 0 || weight > TOTAL_WEIGHT) {
            throw new IllegalArgumentException(
                    "weight must be between 0 and " + TOTAL_WEIGHT + " but was " + weight);
        }
    }
}