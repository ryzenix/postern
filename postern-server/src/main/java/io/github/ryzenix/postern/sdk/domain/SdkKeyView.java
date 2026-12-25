package io.github.ryzenix.postern.sdk.domain;

import java.time.Instant;
import java.util.UUID;

public record SdkKeyView(UUID id, String name, SdkKeyType type, String prefix, Instant createdAt, Instant revokedAt) {}