
package io.github.ryzenix.postern.tenancy.web;

import static io.github.ryzenix.postern.support.TestApi.deleteAs;
import static io.github.ryzenix.postern.support.TestApi.postAs;
import static io.github.ryzenix.postern.support.TestApi.signUpAndLogIn;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.ryzenix.postern.TestcontainersConfiguration;
import io.github.ryzenix.postern.shared.web.RequestIdFilter;
import io.github.ryzenix.postern.support.RowLocks;
import io.github.ryzenix.postern.support.TestApi;
import java.sql.Connection;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.web.context.WebApplicationContext;

/**
 * Flags and environments changing at the same moment. The test holds a database lock to freeze one request in
 * the middle of its transaction, starts the other, waits until the database shows it waiting, and only then lets
 * go. That makes the bad order of events happen every time.
 */
@Tag("integration")
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class EnvironmentRaceIntegrationTest {

    private static final String PROJECT = "/v1/orgs/acme/projects/web-store";
    private static final String ENVS = PROJECT + "/environments";
    private static final String FLAGS = PROJECT + "/flags";
    private static final String QA = "{\"key\": \"qa\", \"name\": \"QA\"}";
    private static final String NEW_CHECKOUT =
            "{\"key\": \"new-checkout\", \"name\": \"Flag\", \"description\": \"A flag\", \"type\": \"BOOLEAN\"}";

    private interface Call {
        ResultActions run() throws Exception;
    }

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private RequestIdFilter requestIdFilter;

    @Autowired
    private JdbcClient jdbc;

    @Autowired
    private DataSource dataSource;

    private final ExecutorService pool = Executors.newFixedThreadPool(4);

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
    }

    @AfterEach
    void cleanUp() {
        pool.shutdownNow();
        jdbc.sql("DELETE FROM organizations").update();
        jdbc.sql("DELETE FROM users").update();
    }

    private static int statusOf(Call call) {
        try {
            return call.run().andReturn().getResponse().getStatus();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    /** Every request gets a thread of its own: the shared common pool has a single thread on a two-core machine. */
    private CompletableFuture<Integer> async(Call call) {
        return CompletableFuture.supplyAsync(() -> statusOf(call), pool);
    }

    private UUID projectId() {
        return jdbc.sql("SELECT id FROM projects WHERE key = 'web-store'")
                .query((rs, n) -> rs.getObject(1, UUID.class))
                .single();
    }

    private UUID devId() {
        return jdbc.sql("SELECT id FROM environments WHERE key = 'dev'")
                .query((rs, n) -> rs.getObject(1, UUID.class))
                .single();
    }

    private long environmentCount() {
        return jdbc.sql("SELECT count(*) FROM environments").query(Long.class).single();
    }

    @Test
    void aFlagBeingCreatedWhileAnEnvironmentIsAddedStillGetsAConfigInIt() throws Exception {
        CompletableFuture<Integer> flag;
        CompletableFuture<Integer> environment;

        // NO KEY UPDATE keeps the row busy for the version bump but lets the foreign keys of new configs through
        String lock = "SELECT 1 FROM environments WHERE id = '" + devId() + "' FOR NO KEY UPDATE";

        try (Connection held = RowLocks.hold(dataSource, lock)) {
            // the flag is written completely and then waits, with the project locked, at the last step
            flag = async(() -> postAs(mvc, ada, FLAGS, NEW_CHECKOUT));
            RowLocks.awaitBlocked(jdbc, "UPDATE environments SET config_version", 1);

            environment = async(() -> postAs(mvc, ada, ENVS, QA));
            RowLocks.awaitBlocked(jdbc, "SELECT 1 FROM projects", 1);

            held.commit();
        }

        assertThat(flag.get(60, TimeUnit.SECONDS)).isEqualTo(201);
        assertThat(environment.get(60, TimeUnit.SECONDS)).isEqualTo(201);
        assertThat(environmentCount()).isEqualTo(4L);

        // no flag lacks a config in any environment
        assertThat(jdbc.sql("SELECT count(*) FROM flags f CROSS JOIN environments e WHERE NOT EXISTS"
                                + " (SELECT 1 FROM flag_configs c WHERE c.flag_id = f.id AND c.environment_id = e.id)")
                        .query(Long.class)
                        .single())
                .isZero();

        assertThat(jdbc.sql("SELECT count(*) FROM flag_configs").query(Long.class).single())
                .isEqualTo(4L);
    }

    @Test
    void twoRemovalsOfTheLastTwoEnvironmentsLeaveExactlyOne() throws Exception {
        deleteAs(mvc, ada, ENVS + "/staging").andExpect(status().isNoContent());

        CompletableFuture<Integer> first;
        CompletableFuture<Integer> second;

        String lock = "SELECT 1 FROM projects WHERE id = '" + projectId() + "' FOR UPDATE";

        try (Connection held = RowLocks.hold(dataSource, lock)) {
            first = async(() -> deleteAs(mvc, ada, ENVS + "/dev"));
            second = async(() -> deleteAs(mvc, ada, ENVS + "/prod"));

            // both have read "two environments left" and both wait to change the set
            RowLocks.awaitBlocked(jdbc, "SELECT 1 FROM projects", 2);

            held.commit();
        }

        List<Integer> statuses =
                List.of(first.get(60, TimeUnit.SECONDS), second.get(60, TimeUnit.SECONDS));

        assertThat(statuses).containsExactlyInAnyOrder(204, 409);
        assertThat(environmentCount()).isEqualTo(1L);
    }
}
