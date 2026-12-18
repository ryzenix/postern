package io.github.ryzenix.postern.evaluation.config;

import java.util.List;

/** A flag config was rejected. Carries every problem found, so the caller can fix them all at once. */
public final class InvalidConfigException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    private final transient List<ConfigProblem> problems;

    public InvalidConfigException(List<ConfigProblem> problems) {
        super(summary(problems));
        this.problems = List.copyOf(problems);
    }

    public List<ConfigProblem> problems() {
        return problems;
    }

    private static String summary(List<ConfigProblem> problems) {
        if (problems.isEmpty()) {
            return "invalid flag config";
        }
        String first = problems.getFirst().toString();
        return problems.size() == 1
                ? "invalid flag config: " + first
                : "invalid flag config: " + first + " (and " + (problems.size() - 1) + " more)";
    }
}