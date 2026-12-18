package io.github.ryzenix.postern.evaluation.config;

import java.util.Objects;

/**
 * One thing wrong with a flag config: where it is and what is wrong.
 *
 * @param path    where in the JSON, such as {@code $.rules[1].conditions.all[0].operator}
 *                ({@code $} is the top of the document)
 * @param message what is wrong, in plain words
 */
public record ConfigProblem(String path, String message) {

    public ConfigProblem {
        Objects.requireNonNull(path, "path");
        Objects.requireNonNull(message, "message");
    }

    @Override
    public String toString() {
        return path + " " + message;
    }
}