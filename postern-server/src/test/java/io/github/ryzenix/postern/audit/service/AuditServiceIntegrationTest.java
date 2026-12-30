package io.github.ryzenix.postern.audit.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.github.ryzenix.postern.TestcontainersConfiguration;
import io.github.ryzenix.postern.audit.domain.AuditAction;
import io.github.ryzenix.postern.audit.domain.AuditEntityType;
import io.github.ryzenix.postern.audit.domain.AuditEvent;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

@Tag("integration")
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class AuditServiceIntegrationTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private record Stored(
            UUID organization,
            UUID actor,
            String action,
            String entityType,
            UUID entity,
            String project,
            String flag,
            String environment,
            String before,
            String after,
            OffsetDateTime createdAt) {}

    @Autowired
    private AuditService audit;

    @Autowired
    private TransactionTemplate transaction;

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
        jdbc.sql("INSERT INTO users (id, email, password_hash, display_name)"
                        + " VALUES (:id, 'ada@example.com', 'hash', 'Ada')")
                .param("id", user)
                .update();
    }

    @AfterEach
    void cleanUp() {
        jdbc.sql("DELETE FROM audit_logs").update();
        jdbc.sql("DELETE FROM organizations").update();
        jdbc.sql("DELETE FROM users").update();
    }

    private AuditEvent flagUpdate() {
        return new AuditEvent(
                organization,
                user,
                AuditAction.UPDATED,
                AuditEntityType.FLAG,
                UUID.randomUUID(),
                "web-store",
                "new-checkout",
                null,
                "{\"name\": \"Old\"}",
                "{\"name\": \"New\"}");
    }

    private long count() {
        return jdbc.sql("SELECT count(*) FROM audit_logs").query(Long.class).single();
    }

    private Stored stored(long id) {
        return jdbc.sql("SELECT organization_id, actor_id, action, entity_type, entity_id, project_key, flag_key,"
                        + " environment_key, CAST(before_state AS text) AS before_state,"
                        + " CAST(after_state AS text) AS after_state, created_at"
                        + " FROM audit_logs WHERE id = :id")
                .param("id", id)
                .query((rs, n) -> new Stored(
                        rs.getObject("organization_id", UUID.class),
                        rs.getObject("actor_id", UUID.class),
                        rs.getString("action"),
                        rs.getString("entity_type"),
                        rs.getObject("entity_id", UUID.class),
                        rs.getString("project_key"),
                        rs.getString("flag_key"),
                        rs.getString("environment_key"),
                        rs.getString("before_state"),
                        rs.getString("after_state"),
                        rs.getObject("created_at", OffsetDateTime.class)))
                .single();
    }

    @Test
    void recordStoresEveryField() {
        UUID entity = UUID.randomUUID();
        AuditEvent event = new AuditEvent(
                organization,
                user,
                AuditAction.TOGGLED,
                AuditEntityType.FLAG_CONFIG,
                entity,
                "web-store",
                "new-checkout",
                "prod",
                "{\"enabled\": false}",
                "{\"enabled\": true}");

        long id = transaction.execute(status -> audit.record(event));

        Stored row = stored(id);
        assertThat(row.organization()).isEqualTo(organization);
        assertThat(row.actor()).isEqualTo(user);
        assertThat(row.action()).isEqualTo("TOGGLED");
        assertThat(row.entityType()).isEqualTo("FLAG_CONFIG");
        assertThat(row.entity()).isEqualTo(entity);
        assertThat(row.project()).isEqualTo("web-store");
        assertThat(row.flag()).isEqualTo("new-checkout");
        assertThat(row.environment()).isEqualTo("prod");
        assertThat(JSON.readTree(row.before())).isEqualTo(JSON.readTree("{\"enabled\": false}"));
        assertThat(JSON.readTree(row.after())).isEqualTo(JSON.readTree("{\"enabled\": true}"));
        assertThat(row.createdAt()).isNotNull();
    }

    @Test
    void idsAreIncreasingAndAreTheOnesReturned() {
        List<Long> ids = transaction.execute(status -> List.of(audit.record(flagUpdate()), audit.record(flagUpdate())));

        assertThat(ids.get(1)).isGreaterThan(ids.get(0));
        List<Long> inTable = jdbc.sql("SELECT id FROM audit_logs ORDER BY id")
                .query(Long.class)
                .list();
        assertThat(inTable).containsExactlyElementsOf(ids);
    }

    @Test
    void aCommittedTransactionKeepsTheRow() {
        transaction.executeWithoutResult(status -> audit.record(flagUpdate()));

        assertThat(count()).isEqualTo(1L);
    }

    @Test
    void aRolledBackTransactionLeavesNoRow() {
        transaction.executeWithoutResult(status -> {
            audit.record(flagUpdate());
            status.setRollbackOnly();
        });

        assertThat(count()).isZero();
    }

    @Test
    void recordingOutsideATransactionIsRefused() {
        assertThrows(IllegalTransactionStateException.class, () -> audit.record(flagUpdate()));

        assertThat(count()).isZero();
    }

    @Test
    void aStateThatIsNotJsonIsRefusedByTheDatabase() {
        AuditEvent bad = new AuditEvent(
                organization,
                user,
                AuditAction.UPDATED,
                AuditEntityType.FLAG,
                UUID.randomUUID(),
                "web-store",
                "new-checkout",
                null,
                "{not json",
                "{}");

        assertThrows(DataAccessException.class, () -> transaction.executeWithoutResult(status -> audit.record(bad)));

        assertThat(count()).isZero();
    }
}