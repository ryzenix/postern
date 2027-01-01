package io.github.ryzenix.postern.flags.web;

import static io.github.ryzenix.postern.support.TestApi.archiveAs;
import static io.github.ryzenix.postern.support.TestApi.patchAs;
import static io.github.ryzenix.postern.support.TestApi.postAs;
import static io.github.ryzenix.postern.support.TestApi.putAs;
import static io.github.ryzenix.postern.support.TestApi.signUpAndLogIn;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import io.github.ryzenix.postern.TestcontainersConfiguration;
import io.github.ryzenix.postern.shared.web.RequestIdFilter;
import io.github.ryzenix.postern.support.Parallel;
import io.github.ryzenix.postern.support.TestApi;
import java.sql.Connection;
import java.sql.Statement;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.web.context.WebApplicationContext;

/**
 * Two requests that both pass the version check and only then meet at the database. To make that happen every
 * time, the test first locks the row ({@code SELECT ... FOR UPDATE}), starts both requests, waits until both of
 * their UPDATE statements are stuck behind the lock, and then lets go. The database lets one UPDATE run, and
 * the other re-checks its WHERE clause against the new row, finds nothing to change and reports it.
 */
@Tag("integration")
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class FlagRaceIntegrationTest {

    private static final String FLAGS = "/v1/orgs/acme/projects/web-store/flags";
    private static final String FLAG = FLAGS + "/new-checkout";
    private static final String DEV = FLAG + "/environments/dev";

    private static final String NEW_CHECKOUT = """
            {"key": "new-checkout", "name": "New checkout",
             "description": "Shows the new checkout", "type": "BOOLEAN"}""";
    private static final String CONFIG_ON =
            "{\"enabled\": true, \"offVariation\": \"off\", \"rules\": [], \"fallthrough\": {\"variation\": \"on\"}}";
    private static final String CONFIG_OFF =
            "{\"enabled\": false, \"offVariation\": \"off\", \"rules\": [], \"fallthrough\": {\"variation\": \"on\"}}";
    private static final String TOGGLE_ON = "{\"enabled\": true}";

    private static final String V1 = "\"1\"";

    private record Reply(int status, String code) {}

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private RequestIdFilter requestIdFilter;

    @Autowired
    private JdbcClient jdbc;

    @Autowired
    private DataSource dataSource;

    private MockMvc mvc;
    private String ada; // OWNER of acme

    @BeforeEach
    void setUp() throws Exception {
        mvc = TestApi.mockMvc(context, requestIdFilter);
        ada = signUpAndLogIn(mvc, "ada@example.com");
        postAs(mvc, ada, "/v1/orgs", "{\"slug\": \"acme\", \"name\": \"Acme Inc\"}")
                .andExpect(status().isCreated());
        postAs(mvc, ada, "/v1/orgs/acme/projects", "{\"key\": \"web-store\", \"name\": \"Web Store\"}")
                .andExpect(status().isCreated());
        postAs(mvc, ada, FLAGS, NEW_CHECKOUT).andExpect(status().isCreated());
    }

    @AfterEach
    void cleanUp() {
        jdbc.sql("DELETE FROM organizations").update();
        jdbc.sql("DELETE FROM users").update();
    }

    // ---- the races ----

    @Test
    void twoChangesToTheSameVersionGiveOneWinnerAndOneConflict() throws Exception {
        List<Reply> replies = raceAtTheWrite(
                flagRowLock(),
                "UPDATE flags SET name",
                () -> reply(patchAs(mvc, ada, FLAG, "{\"name\": \"Name 0\"}", V1)),
                () -> reply(patchAs(mvc, ada, FLAG, "{\"name\": \"Name 1\"}", V1)));

        assertThat(replies).extracting(Reply::status).containsExactlyInAnyOrder(200, 409);
        assertThat(loser(replies).code()).isEqualTo("CONFLICT");
        assertThat(flagName()).isEqualTo("Name " + winnerIndex(replies));
        assertThat(flagVersion()).isEqualTo(2L);
        assertThat(auditRows("UPDATED", "FLAG")).isEqualTo(1L);
    }

    @Test
    void twoConfigReplacesOfTheSameVersionGiveOneWinnerAndOneConflict() throws Exception {
        long devBefore = environmentVersion("dev");

        List<Reply> replies = raceAtTheWrite(
                configRowLock(),
                "UPDATE flag_configs SET",
                () -> reply(putAs(mvc, ada, DEV, CONFIG_ON, V1)),
                () -> reply(putAs(mvc, ada, DEV, CONFIG_OFF, V1)));

        assertThat(replies).extracting(Reply::status).containsExactlyInAnyOrder(200, 409);
        assertThat(loser(replies).code()).isEqualTo("CONFLICT");
        assertThat(configEnabled()).isEqualTo(winnerIndex(replies) == 0);
        assertThat(configVersion()).isEqualTo(2L);
        assertThat(auditRows("UPDATED", "FLAG_CONFIG")).isEqualTo(1L);
        assertThat(environmentVersion("dev")).isEqualTo(devBefore + 1);
    }

    @Test
    void twoArchivesOfTheSameVersionGiveOneWinnerAndOneArchivedConflict() throws Exception {
        List<Long> environmentsBefore = environmentVersions();

        List<Reply> replies = raceAtTheWrite(
                flagRowLock(),
                "UPDATE flags SET archived_at",
                () -> reply(archiveAs(mvc, ada, FLAG, V1)),
                () -> reply(archiveAs(mvc, ada, FLAG, V1)));

        assertThat(replies).extracting(Reply::status).containsExactlyInAnyOrder(200, 409);
        assertThat(loser(replies).code()).isEqualTo("FLAG_ARCHIVED");
        assertThat(flagVersion()).isEqualTo(2L);
        assertThat(auditRows("ARCHIVED", "FLAG")).isEqualTo(1L);
        // the flag left every environment once, not twice
        assertThat(environmentVersions())
                .isEqualTo(environmentsBefore.stream().map(v -> v + 1).toList());
    }

    @Test
    void twoTogglesToTheSameStateBothSucceedButChangeItOnce() throws Exception {
        long devBefore = environmentVersion("dev");

        List<Reply> replies = raceAtTheWrite(
                configRowLock(),
                "UPDATE flag_configs SET",
                () -> reply(postAs(mvc, ada, DEV + "/toggle", TOGGLE_ON)),
                () -> reply(postAs(mvc, ada, DEV + "/toggle", TOGGLE_ON)));

        // the loser asked for a state the config now has, so it is told it is done, and nothing is recorded twice
        assertThat(replies).extracting(Reply::status).containsExactly(200, 200);
        assertThat(configEnabled()).isTrue();
        assertThat(configVersion()).isEqualTo(2L);
        assertThat(auditRows("TOGGLED", "FLAG_CONFIG")).isEqualTo(1L);
        assertThat(environmentVersion("dev")).isEqualTo(devBefore + 1);
    }

    // ---- the machinery ----

    /**
     * Locks a row, starts both requests, waits until both are stuck at their UPDATE and only then releases
     * the lock. Returns the replies in the order the requests were given.
     */
    private List<Reply> raceAtTheWrite(
            String lockSql, String blockedStatement, Callable<Reply> first, Callable<Reply> second)
            throws Exception {
        List<Callable<Reply>> requests = List.of(first, second);
        CompletableFuture<List<Reply>> outcome;
        try (Connection lock = dataSource.getConnection()) {
            lock.setAutoCommit(false);
            try (Statement statement = lock.createStatement()) {
                statement.execute(lockSql);
            }
            outcome = CompletableFuture.supplyAsync(() -> {
                try {
                    return Parallel.run(requests);
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
            });
            awaitBlocked(blockedStatement, 2);
            lock.commit();
        }
        return outcome.get(60, TimeUnit.SECONDS);
    }

    private void awaitBlocked(String statementStart, int expected) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
        while (System.nanoTime() < deadline) {
            long blocked = jdbc.sql("SELECT count(*) FROM pg_stat_activity WHERE datname = current_database()"
                            + " AND wait_event_type = 'Lock' AND query LIKE :start")
                    .param("start", statementStart + "%")
                    .query(Long.class)
                    .single();
            if (blocked >= expected) {
                return;
            }
            Thread.sleep(50);
        }
        throw new IllegalStateException("Both requests did not reach the locked row within 20 seconds.");
    }

    private static Reply reply(ResultActions actions) throws Exception {
        MockHttpServletResponse response = actions.andReturn().getResponse();
        String code = null;
        if (response.getStatus() >= 400) {
            code = JsonPath.read(response.getContentAsString(), "$.code");
        }
        return new Reply(response.getStatus(), code);
    }

    private static int winnerIndex(List<Reply> replies) {
        for (int i = 0; i < replies.size(); i++) {
            if (replies.get(i).status() == 200) {
                return i;
            }
        }
        throw new AssertionError("Nobody won: " + replies);
    }

    private static Reply loser(List<Reply> replies) {
        return replies.get(1 - winnerIndex(replies));
    }

    // ---- reading the database ----

    private UUID flagId() {
        return jdbc.sql("SELECT id FROM flags WHERE key = 'new-checkout'")
                .query((rs, n) -> rs.getObject(1, UUID.class))
                .single();
    }

    private UUID devId() {
        return jdbc.sql("SELECT id FROM environments WHERE key = 'dev'")
                .query((rs, n) -> rs.getObject(1, UUID.class))
                .single();
    }

    private String flagRowLock() {
        return "SELECT 1 FROM flags WHERE id = '" + flagId() + "' FOR UPDATE";
    }

    private String configRowLock() {
        return "SELECT 1 FROM flag_configs WHERE flag_id = '" + flagId() + "' AND environment_id = '" + devId()
                + "' FOR UPDATE";
    }

    private String flagName() {
        return jdbc.sql("SELECT name FROM flags WHERE key = 'new-checkout'").query(String.class).single();
    }

    private long flagVersion() {
        return jdbc.sql("SELECT version FROM flags WHERE key = 'new-checkout'").query(Long.class).single();
    }

    private long configVersion() {
        return jdbc.sql("SELECT c.version FROM flag_configs c JOIN environments e ON e.id = c.environment_id"
                        + " WHERE e.key = 'dev'")
                .query(Long.class)
                .single();
    }

    private boolean configEnabled() {
        return jdbc.sql("SELECT c.enabled FROM flag_configs c JOIN environments e ON e.id = c.environment_id"
                        + " WHERE e.key = 'dev'")
                .query(Boolean.class)
                .single();
    }

    private long environmentVersion(String key) {
        return jdbc.sql("SELECT config_version FROM environments WHERE key = :key")
                .param("key", key)
                .query(Long.class)
                .single();
    }

    private List<Long> environmentVersions() {
        return jdbc.sql("SELECT config_version FROM environments ORDER BY key").query(Long.class).list();
    }

    private long auditRows(String action, String entityType) {
        return jdbc.sql("SELECT count(*) FROM audit_logs WHERE action = :action AND entity_type = :type")
                .param("action", action)
                .param("type", entityType)
                .query(Long.class)
                .single();
    }
}