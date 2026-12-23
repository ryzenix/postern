package io.github.ryzenix.postern.sdk.web;

import io.github.ryzenix.postern.sdk.domain.SdkKeyType;
import io.github.ryzenix.postern.sdk.domain.SdkKeyView;
import java.time.Instant;
import java.util.UUID;

/** What a list shows: never the key itself. */
public record SdkKeyResponse(UUID id, String name, SdkKeyType type, String prefix, Instant createdAt, Instant revokedAt) {

    static SdkKeyResponse from(SdkKeyView view) {
        return new SdkKeyResponse(
                view.id(), view.name(), view.type(), view.prefix(), view.createdAt(), view.revokedAt());
    }
}