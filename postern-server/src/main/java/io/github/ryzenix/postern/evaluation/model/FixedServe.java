package io.github.ryzenix.postern.evaluation.model;

/** Always serve this one variation. */
public record FixedServe(String variationKey) implements Serve {

    public FixedServe {
        Checks.requireText(variationKey, "variationKey");
    }
}