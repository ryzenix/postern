package io.github.ryzenix.postern.audit.domain;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Plain SQL for audit_logs. Only {@code AuditService} may use it (an architecture test enforces that). */
@Repository
public class AuditRepository {

    private final JdbcClient jdbc;

    public AuditRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Inserts the row and returns the id the database gave it. */
    public long insert(AuditEvent event) {
        return jdbc.sql("INSERT INTO audit_logs (organization_id, actor_id, action, entity_type, entity_id,"
                                + " project_key, flag_key, environment_key, before_state, after_state)"
                                + " VALUES (:organization, :actor, :action, :entityType, :entity,"
                                + " :project, :flag, CAST(:environment AS text),"
                                + " CAST(:before AS jsonb), CAST(:after AS jsonb)) RETURNING id")
                .param("organization", event.organizationId())
                .param("actor", event.actorId())
                .param("action", event.action().name())
                .param("entityType", event.entityType().name())
                .param("entity", event.entityId())
                .param("project", event.projectKey())
                .param("flag", event.flagKey())
                .param("environment", event.environmentKey())
                .param("before", event.beforeJson())
                .param("after", event.afterJson())
                .query(Long.class)
                .single();
    }
}