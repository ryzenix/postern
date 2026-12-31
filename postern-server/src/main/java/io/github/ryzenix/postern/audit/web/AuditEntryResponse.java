package io.github.ryzenix.postern.audit.web;

import io.github.ryzenix.postern.audit.domain.AuditEntry;
import io.github.ryzenix.postern.audit.domain.AuditPage;
import io.github.ryzenix.postern.shared.web.CursorResponse;
import io.github.ryzenix.postern.shared.web.KeysetPaging;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import tools.jackson.databind.JsonNode;

/** One audit row as the API shows it. Every audit endpoint uses this, so they all look the same. */
public record AuditEntryResponse(
        long id,
        String action,
        String entityType,
        UUID entityId,
        String projectKey,
        String flagKey,
        String environmentKey,
        UUID actorId,
        String actorName,
        JsonNode before,
        JsonNode after,
        Instant createdAt) {

    public static AuditEntryResponse from(AuditEntry entry) {
        return new AuditEntryResponse(
                entry.id(),
                entry.action().name(),
                entry.entityType().name(),
                entry.entityId(),
                entry.projectKey(),
                entry.flagKey(),
                entry.environmentKey(),
                entry.actorId(),
                entry.actorName(),
                entry.before(),
                entry.after(),
                entry.createdAt());
    }

    /** The page as the API shows it. The cursor of the next page is the id of this page's last row. */
    public static CursorResponse<AuditEntryResponse> page(AuditPage page) {
        List<AuditEntryResponse> items =
                page.entries().stream().map(AuditEntryResponse::from).toList();
        String next = page.hasMore()
                ? KeysetPaging.encode(page.entries().get(page.entries().size() - 1).id())
                : null;
        return new CursorResponse<>(items, next);
    }
}