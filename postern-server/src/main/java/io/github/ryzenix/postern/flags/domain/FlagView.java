package io.github.ryzenix.postern.flags.domain;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** A stored flag with its variations, in position order. {@code archivedAt} is null while the flag is active. */
public record FlagView(
        UUID id,
        String key,
        String name,
        String description,
        FlagType type,
        Instant archivedAt,
        long version,
        Instant createdAt,
        Instant updatedAt,
        List<VariationView> variations) {}