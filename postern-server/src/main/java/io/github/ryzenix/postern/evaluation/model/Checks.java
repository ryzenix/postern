package io.github.ryzenix.postern.evaluation.model;

import java.util.Objects;

/** Small checks shared by the model types, so invalid objects can never exist. */
final class Checks {

    private Checks() {}

    static String requireText(String value, String name) {
        Objects.requireNonNull(value, name);
        if (value.isBlank()) {
            throw new IllegalArgumentException(name + " must not be blank");
        }
        return value;
    }
}