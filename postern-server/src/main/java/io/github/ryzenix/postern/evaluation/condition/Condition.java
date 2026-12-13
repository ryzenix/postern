package io.github.ryzenix.postern.evaluation.condition;

import io.github.ryzenix.postern.evaluation.model.EvaluationContext;

/** A yes/no question about a user. Rules use conditions to decide who they apply to. */
@FunctionalInterface
public interface Condition {

    boolean test(EvaluationContext context);
}