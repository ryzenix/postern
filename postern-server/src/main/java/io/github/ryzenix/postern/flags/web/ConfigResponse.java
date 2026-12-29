package io.github.ryzenix.postern.flags.web;

import io.github.ryzenix.postern.flags.domain.ConfigView;
import java.time.Instant;
import tools.jackson.databind.JsonNode;

public record ConfigResponse(
        String environment,
        boolean enabled,
        String offVariation,
        JsonNode rules,
        JsonNode fallthrough,
        long version,
        Instant updatedAt) {

    static ConfigResponse from(ConfigView view) {
        return new ConfigResponse(
                view.environmentKey(),
                view.enabled(),
                view.offVariationKey(),
                view.rules(),
                view.fallthrough(),
                view.version(),
                view.updatedAt());
    }
}