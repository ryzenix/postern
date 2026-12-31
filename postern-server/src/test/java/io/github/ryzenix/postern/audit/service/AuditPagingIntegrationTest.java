package io.github.ryzenix.postern.audit.service;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.ryzenix.postern.TestcontainersConfiguration;
import io.github.ryzenix.postern.audit.domain.AuditAction;
import io.github.ryzenix.postern.audit.domain.AuditEntityType;
import io.github.ryzenix.postern.audit.domain.AuditEntry;
import io.github.ryzenix.postern.audit.domain.AuditEvent;
import io.github.ryzenix.postern.audit.domain.AuditPage;
import io.github.ryzenix.postern.audit.domain.AuditQuery;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

@Tag("integration")
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class AuditPagingIntegrationTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();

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

    private long flagRow(UUID org, String project, String flag) {
        AuditEvent event = new AuditEvent(
                org,
                user,
                AuditAction.UPDATED,
                AuditEntityType.FLAG,
                UUID.randomUUID(),
                project,
                flag,
                null,
                "{\"n\": 1}",
                "{\"n\": 2}");
        return transaction.execute(status -> audit.record(event));
    }

    private long flagRow(String project, String flag) {
        return flagRow(organization, project, flag);
    }

    private long configRow(String project, String flag) {
        AuditEvent event = new AuditEvent(
                organization,
                user,
                AuditAction.TOGGLED,
                AuditEntityType.FLAG_CONFIG,
                UUID.randomUUID(),
                project,
                flag,
                "dev",
                "{\"enabled\": false}",
                "{\"enabled\": true}");
        return transaction.execute(status -> audit.record(event));
    }

    private AuditPage page(int limit, Long before) {
        return audit.page(new AuditQuery(organization, null, null, null, before, limit));
    }

    private AuditPage query(String project, String flag, AuditEntityType type) {
        return audit.page(new AuditQuery(organization, project, flag, type, null, AuditQuery.MAX_LIMIT));
    }

    private static List<Long> ids(AuditPage page) {
        return page.entries().stream().map(AuditEntry::id).toList();
    }

    @Test
    void pagesRunNewestFirstUntilTheLastRow() {
        long r1 = flagRow("web-store", "f");
        long r2 = flagRow("web-store", "f");
        long r3 = flagRow("web-store", "f");
        long r4 = flagRow("web-store", "f");
        long r5 = flagRow("web-store", "f");

        AuditPage first = page(2, null);
        assertThat(ids(first)).containsExactly(r5, r4);
        assertThat(first.hasMore()).isTrue();

        AuditPage second = page(2, r4);
        assertThat(ids(second)).containsExactly(r3, r2);
        assertThat(second.hasMore()).isTrue();

        AuditPage third = page(2, r2);
        assertThat(ids(third)).containsExactly(r1);
        assertThat(third.hasMore()).isFalse();
    }

    @Test
    void aLastPageThatIsExactlyFullHasNoNextPage() {
        long r1 = flagRow("web-store", "f");
        long r2 = flagRow("web-store", "f");
        long r3 = flagRow("web-store", "f");
        long r4 = flagRow("web-store", "f");

        AuditPage first = page(2, null);
        assertThat(ids(first)).containsExactly(r4, r3);
        assertThat(first.hasMore()).isTrue();

        AuditPage second = page(2, r3);
        assertThat(ids(second)).containsExactly(r2, r1);
        assertThat(second.hasMore()).isFalse();
    }

    @Test
    void aRowAddedWhileReadingDoesNotShiftTheNextPage() {
        long r1 = flagRow("web-store", "f");
        long r2 = flagRow("web-store", "f");
        long r3 = flagRow("web-store", "f");
        long r4 = flagRow("web-store", "f");
        AuditPage first = page(2, null);
        assertThat(ids(first)).containsExactly(r4, r3);

        flagRow("web-store", "f"); // a new change arrives between the two page requests

        AuditPage second = page(2, r3);
        assertThat(ids(second)).containsExactly(r2, r1);
        assertThat(second.hasMore()).isFalse();
    }

    @Test
    void otherOrganizationsRowsAreNeverShown() {
        UUID other = UUID.randomUUID();
        jdbc.sql("INSERT INTO organizations (id, slug, name) VALUES (:id, 'other', 'Other')")
                .param("id", other)
                .update();
        long mine = flagRow("web-store", "f");
        long theirs = flagRow(other, "web-store", "f");

        assertThat(ids(page(10, null))).containsExactly(mine);
        assertThat(ids(audit.page(new AuditQuery(other, null, null, null, null, 10))))
                .containsExactly(theirs);
    }

    @Test
    void filtersNarrowTheRows() {
        long a = flagRow("web-store", "new-checkout");
        long b = flagRow("web-store", "dark-mode");
        long c = flagRow("mobile", "new-checkout");
        long d = configRow("web-store", "new-checkout");

        assertThat(ids(query("web-store", null, null))).containsExactlyInAnyOrder(a, b, d);
        assertThat(ids(query(null, "new-checkout", null))).containsExactlyInAnyOrder(a, c, d);
        assertThat(ids(query("web-store", "new-checkout", null))).containsExactlyInAnyOrder(a, d);
        assertThat(ids(query(null, null, AuditEntityType.FLAG_CONFIG))).containsExactly(d);
        assertThat(ids(query(null, null, AuditEntityType.FLAG))).containsExactlyInAnyOrder(a, b, c);
    }

    @Test
    void theActorNameComesFromTheUserAndIsNullOnceTheUserIsGone() {
        flagRow("web-store", "f");

        AuditEntry before = page(10, null).entries().get(0);
        assertThat(before.actorId()).isEqualTo(user);
        assertThat(before.actorName()).isEqualTo("Ada");

        jdbc.sql("DELETE FROM users WHERE id = :id").param("id", user).update();

        List<AuditEntry> after = page(10, null).entries();
        assertThat(after).hasSize(1);
        assertThat(after.get(0).actorId()).isNull();
        assertThat(after.get(0).actorName()).isNull();
    }

    @Test
    void statesAndMetadataComeBackAsStored() {
        flagRow("web-store", "new-checkout");

        AuditEntry entry = page(10, null).entries().get(0);

        assertThat(entry.action()).isEqualTo(AuditAction.UPDATED);
        assertThat(entry.entityType()).isEqualTo(AuditEntityType.FLAG);
        assertThat(entry.projectKey()).isEqualTo("web-store");
        assertThat(entry.flagKey()).isEqualTo("new-checkout");
        assertThat(entry.environmentKey()).isNull();
        assertThat(entry.before()).isEqualTo(JSON.readTree("{\"n\": 1}"));
        assertThat(entry.after()).isEqualTo(JSON.readTree("{\"n\": 2}"));
        assertThat(entry.createdAt()).isNotNull();
    }
}