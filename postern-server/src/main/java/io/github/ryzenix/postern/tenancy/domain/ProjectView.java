package io.github.ryzenix.postern.tenancy.domain;

import java.time.Instant;
import java.util.UUID;

public record ProjectView(UUID id, String key, String name, Instant createdAt) {}