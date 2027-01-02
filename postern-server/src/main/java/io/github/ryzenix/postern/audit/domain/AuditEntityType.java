package io.github.ryzenix.postern.audit.domain;

/** What it happened to. The names are the ones the database accepts in audit_logs.entity_type. */
public enum AuditEntityType {
    FLAG,
    FLAG_CONFIG,
    ENVIRONMENT
}