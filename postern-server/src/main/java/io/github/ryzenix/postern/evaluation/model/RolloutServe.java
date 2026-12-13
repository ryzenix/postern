package io.github.ryzenix.postern.evaluation.model;

import java.util.List;
import java.util.Objects;

/** A percentage rollout: users are spread over variations by weight. Weights add up to 10,000. */
public record RolloutServe(List<Split> splits) implements Serve {

    public RolloutServe {
        splits = List.copyOf(Objects.requireNonNull(splits, "splits"));
        if (splits.isEmpty()) {
            throw new IllegalArgumentException("a rollout needs at least one split");
        }
        long total = splits.stream().mapToLong(Split::weight).sum();
        if (total != Split.TOTAL_WEIGHT) {
            throw new IllegalArgumentException(
                    "split weights must add up to " + Split.TOTAL_WEIGHT + " but add up to " + total);
        }
    }
}