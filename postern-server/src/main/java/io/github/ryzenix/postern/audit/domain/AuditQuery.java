package io.github.ryzenix.postern.audit.domain;

import java.util.UUID;

/**
 * Which rows to read: always one organization, newest first, optionally narrowed, one page at a time.
 * {@code beforeId} is the id of the last row of the previous page (null for the first page).
 */
public record AuditQuery(
        UUID organizationId,
        String projectKey,
        String flagKey,
        AuditEntityType entityType,
        Long beforeId,
        int limit) {

    public static final int DEFAULT_LIMIT = 50;
    public static final int MAX_LIMIT = 100;

    public AuditQuery {
        if (organizationId == null) {
            throw new IllegalArgumentException("organizationId is required");
        }
        if (limit < 1 || limit > MAX_LIMIT) {
            throw new IllegalArgumentException("limit must be between 1 and " + MAX_LIMIT);
        }
    }
}