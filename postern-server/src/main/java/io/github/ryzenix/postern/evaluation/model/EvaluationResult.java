package io.github.ryzenix.postern.evaluation.model;

import java.util.Objects;

/** The answer to one evaluation: which variation, its value, and why. */
public record EvaluationResult(String variationKey, Object value, Reason reason) {

    public EvaluationResult {
        Objects.requireNonNull(reason, "reason");
    }
}