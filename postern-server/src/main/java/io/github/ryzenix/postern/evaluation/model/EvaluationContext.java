package io.github.ryzenix.postern.evaluation.model;

import java.util.Map;
import java.util.Objects;

/** The facts about one user: a required key plus optional attributes such as country or plan. */
public record EvaluationContext(String key, Map<String, Object> attributes) {

    public EvaluationContext {
        Checks.requireText(key, "key");
        attributes = Map.copyOf(Objects.requireNonNull(attributes, "attributes"));
    }

    public static EvaluationContext of(String key) {
        return new EvaluationContext(key, Map.of());
    }

    /** Returns the attribute's value, or null when the user has no such attribute. */
    public Object attribute(String name) {
        return attributes.get(name);
    }
}