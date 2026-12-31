package io.github.ryzenix.postern.audit.domain;

import java.util.List;

/** One page of entries, newest first, and whether older entries exist beyond it. */
public record AuditPage(List<AuditEntry> entries, boolean hasMore) {}