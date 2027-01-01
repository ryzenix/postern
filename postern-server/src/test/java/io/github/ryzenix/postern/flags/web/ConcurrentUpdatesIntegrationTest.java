package io.github.ryzenix.postern.flags.web;

import static io.github.ryzenix.postern.support.TestApi.patchAs;
import static io.github.ryzenix.postern.support.TestApi.postAs;
import static io.github.ryzenix.postern.support.TestApi.putAs;
import static io.github.ryzenix.postern.support.TestApi.signUpAndLogIn;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.ryzenix.postern.TestcontainersConfiguration;
import io.github.ryzenix.postern.shared.web.RequestIdFilter;
import io.github.ryzenix.postern.support.Parallel;
import io.github.ryzenix.postern.support.TestApi;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.context.WebApplicationContext;

/**
 * Ten requests that all read version 1 and all try to change it, started at the same moment on ten real
 * threads. How the database interleaves them is not ours to choose, so these tests only check what must be
 * true whatever the interleaving is: exactly one wins, the others are refused, and nothing else changes.
 */
@Tag("integration")
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class ConcurrentUpdatesIntegrationTest {

    private static final int THREADS = 10;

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

    private static final String V1 = "\"1\"";

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private RequestIdFilter requestIdFilter;

    @Autowired
    private JdbcClient jdbc;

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

    /** The config versions of dev, prod and staging, in that (alphabetical) order. */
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

    @Test
    void tenChangesToTheSameFlagVersionHaveExactlyOneWinner() throws Exception {
        List<Long> environmentsBefore = environmentVersions();
        List<Callable<Integer>> requests = new ArrayList<>();
        for (int i = 0; i < THREADS; i++) {
            String body = "{\"name\": \"Name " + i + "\"}";
            requests.add(() -> patchAs(mvc, ada, FLAG, body, V1).andReturn().getResponse().getStatus());
        }

        List<Integer> statuses = Parallel.run(requests);

        // the losers see either 409 (they raced past the check) or 412 (they started after the winner committed)
        assertThat(statuses).filteredOn(s -> s == 200).hasSize(1);
        assertThat(statuses)
                .filteredOn(s -> s != 200)
                .hasSize(THREADS - 1)
                .allMatch(s -> s == 409 || s == 412);
        String winnersName = "Name " + statuses.indexOf(200);
        assertThat(flagName()).isEqualTo(winnersName);
        assertThat(flagVersion()).isEqualTo(2L);
        assertThat(auditRows("UPDATED", "FLAG")).isEqualTo(1L);
        assertThat(jdbc.sql("SELECT CAST(after_state ->> 'name' AS text) FROM audit_logs"
                                + " WHERE action = 'UPDATED' AND entity_type = 'FLAG'")
                        .query(String.class)
                        .list())
                .containsExactly(winnersName);
        assertThat(environmentVersions()).isEqualTo(environmentsBefore); // a PATCH never bumps an environment
    }

    @Test
    void tenReplacesOfTheSameConfigVersionHaveExactlyOneWinner() throws Exception {
        List<Long> environmentsBefore = environmentVersions();
        List<Callable<Integer>> requests = new ArrayList<>();
        for (int i = 0; i < THREADS; i++) {
            String body = i % 2 == 0 ? CONFIG_ON : CONFIG_OFF;
            requests.add(() -> putAs(mvc, ada, DEV, body, V1).andReturn().getResponse().getStatus());
        }

        List<Integer> statuses = Parallel.run(requests);

        assertThat(statuses).filteredOn(s -> s == 200).hasSize(1);
        assertThat(statuses)
                .filteredOn(s -> s != 200)
                .hasSize(THREADS - 1)
                .allMatch(s -> s == 409 || s == 412);
        assertThat(configEnabled()).isEqualTo(statuses.indexOf(200) % 2 == 0);
        assertThat(configVersion()).isEqualTo(2L);
        assertThat(auditRows("UPDATED", "FLAG_CONFIG")).isEqualTo(1L);
        // only the environment that was changed moved on, and only once
        List<Long> environmentsAfter = environmentVersions();
        int moved = 0;
        for (int i = 0; i < environmentsAfter.size(); i++) {
            long delta = environmentsAfter.get(i) - environmentsBefore.get(i);
            assertThat(delta).isBetween(0L, 1L);
            moved += (int) delta;
        }
        assertThat(moved).isEqualTo(1);
    }
}