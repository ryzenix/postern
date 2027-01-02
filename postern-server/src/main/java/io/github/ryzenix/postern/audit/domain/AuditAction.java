package io.github.ryzenix.postern.audit.domain;

/** What happened. The names are the ones the database accepts in audit_logs.action. */
public enum AuditAction {
    CREATED,
    UPDATED,
    TOGGLED,
    ARCHIVED,
    DELETED
}