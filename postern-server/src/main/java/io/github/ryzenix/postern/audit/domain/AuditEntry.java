package io.github.ryzenix.postern.audit.domain;

import java.time.Instant;
import java.util.UUID;
import tools.jackson.databind.JsonNode;

/** One stored audit row as a reader sees it. The actor is null once the user has been deleted. */
public record AuditEntry(
        long id,
        UUID actorId,
        String actorName,
        AuditAction action,
        AuditEntityType entityType,
        UUID entityId,
        String projectKey,
        String flagKey,
        String environmentKey,
        JsonNode before,
        JsonNode after,
        Instant createdAt) {}