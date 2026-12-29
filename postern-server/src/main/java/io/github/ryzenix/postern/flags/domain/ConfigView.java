package io.github.ryzenix.postern.flags.domain;

import java.time.Instant;
import java.util.UUID;
import tools.jackson.databind.JsonNode;

/** The config of one flag in one environment, as stored. */
public record ConfigView(
        UUID id,
        String environmentKey,
        boolean enabled,
        String offVariationKey,
        JsonNode rules,
        JsonNode fallthrough,
        long version,
        Instant updatedAt) {}