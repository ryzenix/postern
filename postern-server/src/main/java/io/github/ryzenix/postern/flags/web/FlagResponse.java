package io.github.ryzenix.postern.flags.web;

import io.github.ryzenix.postern.flags.domain.FlagType;
import io.github.ryzenix.postern.flags.domain.FlagView;
import java.time.Instant;
import java.util.List;

public record FlagResponse(
        String key,
        String name,
        String description,
        FlagType type,
        Instant archivedAt,
        long version,
        List<VariationResponse> variations,
        Instant createdAt,
        Instant updatedAt) {

    static FlagResponse from(FlagView view) {
        return new FlagResponse(
                view.key(),
                view.name(),
                view.description(),
                view.type(),
                view.archivedAt(),
                view.version(),
                view.variations().stream().map(VariationResponse::from).toList(),
                view.createdAt(),
                view.updatedAt());
    }
}