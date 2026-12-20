package io.github.ryzenix.postern.evaluation.model;

import io.github.ryzenix.postern.evaluation.condition.Condition;
import java.util.Objects;

/** One targeting rule: if the condition matches a user, serve this. */
public record Rule(String id, Condition condition, Serve serve) {

    public Rule {
        Checks.requireText(id, "id");
        Objects.requireNonNull(condition, "condition");
        Objects.requireNonNull(serve, "serve");
    }
}