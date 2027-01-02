package io.github.ryzenix.postern.audit.domain;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Plain SQL for audit_logs. Only {@code AuditService} may use it (an architecture test enforces that). */
@Repository
public class AuditRepository {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final JdbcClient jdbc;

    public AuditRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Inserts the row and returns the id the database gave it. */
    public long insert(AuditEvent event) {
        return jdbc.sql("INSERT INTO audit_logs (organization_id, actor_id, action, entity_type, entity_id,"
                                + " project_key, flag_key, environment_key, before_state, after_state)"
                                + " VALUES (:organization, :actor, :action, :entityType, :entity,"
                                + " :project, CAST(:flag AS text), CAST(:environment AS text),"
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

    /**
     * Reads one page, newest first, with the keyset rule {@code id < beforeId}. It asks for one row more than
     * the limit, so the caller can tell whether another page exists. The index on (organization_id, id DESC)
     * serves this without skipping over rows.
     */
    public List<AuditEntry> find(AuditQuery query) {
        return jdbc.sql("SELECT a.id, a.actor_id, u.display_name AS actor_name, a.action, a.entity_type,"
                                + " a.entity_id, a.project_key, a.flag_key, a.environment_key,"
                                + " CAST(a.before_state AS text) AS before_state,"
                                + " CAST(a.after_state AS text) AS after_state, a.created_at"
                                + " FROM audit_logs a LEFT JOIN users u ON u.id = a.actor_id"
                                + " WHERE a.organization_id = :organization"
                                + " AND (CAST(:project AS text) IS NULL OR a.project_key = CAST(:project AS text))"
                                + " AND (CAST(:flag AS text) IS NULL OR a.flag_key = CAST(:flag AS text))"
                                + " AND (CAST(:entityType AS text) IS NULL OR a.entity_type = CAST(:entityType AS text))"
                                + " AND (CAST(:before AS bigint) IS NULL OR a.id < CAST(:before AS bigint))"
                                + " ORDER BY a.id DESC LIMIT :limit")
                .param("organization", query.organizationId())
                .param("project", query.projectKey())
                .param("flag", query.flagKey())
                .param("entityType", query.entityType() == null ? null : query.entityType().name())
                .param("before", query.beforeId())
                .param("limit", query.limit() + 1)
                .query(AuditRepository::row)
                .list();
    }

    private static AuditEntry row(ResultSet rs, int rowNumber) throws SQLException {
        return new AuditEntry(
                rs.getLong("id"),
                rs.getObject("actor_id", UUID.class),
                rs.getString("actor_name"),
                AuditAction.valueOf(rs.getString("action")),
                AuditEntityType.valueOf(rs.getString("entity_type")),
                rs.getObject("entity_id", UUID.class),
                rs.getString("project_key"),
                rs.getString("flag_key"),
                rs.getString("environment_key"),
                json(rs.getString("before_state")),
                json(rs.getString("after_state")),
                rs.getObject("created_at", OffsetDateTime.class).toInstant());
    }

    private static JsonNode json(String text) {
        return text == null ? null : JSON.readTree(text);
    }
}