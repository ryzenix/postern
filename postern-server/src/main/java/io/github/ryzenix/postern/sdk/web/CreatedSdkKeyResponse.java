package io.github.ryzenix.postern.sdk.web;

import io.github.ryzenix.postern.sdk.domain.CreatedSdkKey;
import io.github.ryzenix.postern.sdk.domain.SdkKeyType;
import java.time.Instant;
import java.util.UUID;

/** The only response that ever contains the full key. */
public record CreatedSdkKeyResponse(
        UUID id, String name, SdkKeyType type, String prefix, String key, Instant createdAt) {

    static CreatedSdkKeyResponse from(CreatedSdkKey created) {
        return new CreatedSdkKeyResponse(
                created.key().id(),
                created.key().name(),
                created.key().type(),
                created.key().prefix(),
                created.secret(),
                created.key().createdAt());
    }

    @Override
    public String toString() {
        return "CreatedSdkKeyResponse[id=" + id + ", prefix=" + prefix + ", key=***]";
    }
}