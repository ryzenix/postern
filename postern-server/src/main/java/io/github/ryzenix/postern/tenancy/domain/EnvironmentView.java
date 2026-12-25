package io.github.ryzenix.postern.tenancy.domain;

import java.time.Instant;
import java.util.UUID;

public record EnvironmentView(UUID id, String key, String name, long configVersion, Instant createdAt) {}