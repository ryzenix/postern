
package io.github.ryzenix.postern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;

/** Checks that migration V3 makes the audit log append-only and keeps its shape. */
@Tag("integration")
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class MigrationV3Test {

    @Autowired
    private JdbcClient jdbc;

    private UUID organization;
    private UUID user;

    @BeforeEach
    void setUp() {
        organization = UUID.randomUUID();
        jdbc.sql("INSERT INTO organizations (id, slug, name) VALUES (:id, 'acme', 'Acme')")
                .param("id", organization)
                .update();

        user = UUID.randomUUID();
        jdbc.sql("INSERT INTO users (id, email, password_hash, display_name) VALUES (:id, 'ada@example.com', 'hash', 'Ada')")
                .param("id", user)
                .update();
    }

    @AfterEach
    void cleanUp() {
        jdbc.sql("DELETE FROM audit_logs").update();
        jdbc.sql("DELETE FROM organizations").update();
        jdbc.sql("DELETE FROM users").update();
    }

    @Test
    void auditIdsAreAssignedByTheDatabaseAndIncrease() {
        long first = audit("CREATED", "FLAG");
        long second = audit("UPDATED", "FLAG");

        assertThat(second).isGreaterThan(first);
    }

    @Test
    void theCallerCannotChooseAnAuditId() {
        assertThatThrownBy(() -> jdbc.sql("INSERT INTO audit_logs (id, organization_id, action, entity_type, entity_id)"
                                + " VALUES (99, :org, 'CREATED', 'FLAG', :entity)")
                        .param("org", organization)
                        .param("entity", UUID.randomUUID())
                        .update())
                .isInstanceOf(DataAccessException.class)
                .rootCause()
                .hasMessageContaining("non-DEFAULT");
    }

    @ParameterizedTest
    @ValueSource(strings = {"PURGED", "created", ""})
    void auditActionMustBeKnown(String badAction) {
        assertThatThrownBy(() -> audit(badAction, "FLAG"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"CREATED", "UPDATED", "TOGGLED", "ARCHIVED", "DELETED"})
    void auditAcceptsTheKnownActions(String action) {
        audit(action, "FLAG");
        assertThat(count()).isEqualTo(1L);
    }

    @Test
    void auditEntityTypeMustBeKnown() {
        assertThatThrownBy(() -> audit("CREATED", "USER"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"FLAG", "FLAG_CONFIG", "ENVIRONMENT"})
    void auditAcceptsTheKnownEntityTypes(String entityType) {
        audit("CREATED", entityType);
        assertThat(count()).isEqualTo(1L);
    }

    @Test
    void beforeAndAfterStatesAreOptionalJson() {
        jdbc.sql("INSERT INTO audit_logs (organization_id, action, entity_type, entity_id, before_state, after_state)"
                        + " VALUES (:org, 'UPDATED', 'FLAG_CONFIG', :entity, CAST(:before AS jsonb), CAST(:after AS jsonb))")
                .param("org", organization)
                .param("entity", UUID.randomUUID())
                .param("before", "{\"enabled\": false}")
                .param("after", "{\"enabled\": true}")
                .update();

        audit("CREATED", "FLAG");

        assertThat(count()).isEqualTo(2L);
    }

    @Test
    void anAuditRowCannotBeUpdated() {
        long id = audit("CREATED", "FLAG");

        assertThatThrownBy(() -> jdbc.sql("UPDATE audit_logs SET flag_key = 'tampered' WHERE id = :id")
                        .param("id", id)
                        .update())
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("append-only");
    }

    @Test
    void deletingAUserKeepsTheirAuditRowsWithoutAnActor() {
        audit("CREATED", "FLAG");

        jdbc.sql("DELETE FROM users WHERE id = :id").param("id", user).update();

        List<Object> actors = jdbc.sql("SELECT actor_id FROM audit_logs")
                .query((rs, n) -> rs.getObject("actor_id"))
                .list();

        assertThat(actors).hasSize(1).containsOnlyNulls();
    }

    @Test
    void deletingAnOrganizationRemovesItsAuditRows() {
        audit("CREATED", "FLAG");

        jdbc.sql("DELETE FROM organizations WHERE id = :id").param("id", organization).update();

        assertThat(count()).isZero();
    }

    @ParameterizedTest
    @ValueSource(strings = {"ix_audit_org_id_desc", "ix_audit_entity_id_desc"})
    void theAuditIndexesFromThePlanExist(String indexName) {
        Long found = jdbc.sql("SELECT count(*) FROM pg_indexes WHERE indexname = :name")
                .param("name", indexName)
                .query(Long.class)
                .single();

        assertThat(found).isEqualTo(1L);
    }

    private long audit(String action, String entityType) {
        return jdbc.sql("INSERT INTO audit_logs (organization_id, actor_id, action, entity_type, entity_id)"
                        + " VALUES (:org, :actor, :action, :entityType, :entity) RETURNING id")
                .param("org", organization)
                .param("actor", user)
                .param("action", action)
                .param("entityType", entityType)
                .param("entity", UUID.randomUUID())
                .query(Long.class)
                .single();
    }

    private long count() {
        return jdbc.sql("SELECT count(*) FROM audit_logs").query(Long.class).single();
    }
}
