package io.github.ryzenix.postern.flags.web;

import static io.github.ryzenix.postern.support.TestApi.archiveAs;
import static io.github.ryzenix.postern.support.TestApi.patchAs;
import static io.github.ryzenix.postern.support.TestApi.postAs;
import static io.github.ryzenix.postern.support.TestApi.putAs;
import static io.github.ryzenix.postern.support.TestApi.signUpAndLogIn;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.ryzenix.postern.TestcontainersConfiguration;
import io.github.ryzenix.postern.shared.web.RequestIdFilter;
import io.github.ryzenix.postern.support.TestApi;
import io.github.ryzenix.postern.tenancy.service.EnvironmentVersionService;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.web.context.WebApplicationContext;

@Tag("integration")
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class FlagConfigVersionIntegrationTest {

    private static final String FLAGS = "/v1/orgs/acme/projects/web-store/flags";
    private static final String FLAG = FLAGS + "/new-checkout";
    private static final String DEV = FLAG + "/environments/dev";
    private static final String PROD = FLAG + "/environments/prod";

    private static final String NEW_CHECKOUT = """
            {"key": "new-checkout", "name": "New checkout",
             "description": "Shows the new checkout", "type": "BOOLEAN"}""";
    private static final String DARK_MODE = """
            {"key": "dark-mode", "name": "Dark mode",
             "description": "Dark theme", "type": "BOOLEAN"}""";
    private static final String CONFIG_ON =
            "{\"enabled\": true, \"offVariation\": \"off\", \"rules\": [], \"fallthrough\": {\"variation\": \"on\"}}";
    private static final String TOGGLE_ON = "{\"enabled\": true}";

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private RequestIdFilter requestIdFilter;

    @Autowired
    private JdbcClient jdbc;

    @Autowired
    private EnvironmentVersionService environmentVersions;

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
        jdbc.sql("DELETE FROM organizations").update();
        jdbc.sql("DELETE FROM users").update();
    }

    /** Environment key to config version, for the only project of the test. */
    private Map<String, Long> versions() {
        return read("SELECT key, config_version FROM environments");
    }

    /** "projectId/environmentKey" to config version, across all projects. */
    private Map<String, Long> versionsByProject() {
        return read("SELECT CAST(project_id AS text) || '/' || key, config_version FROM environments");
    }

    private Map<String, Long> read(String sql) {
        return jdbc.sql(sql)
                .query((rs, n) -> Map.entry(rs.getString(1), rs.getLong(2)))
                .list()
                .stream()
                .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
    }

    /** The snapshot with the named environments one version higher. */
    private static Map<String, Long> bumped(Map<String, Long> before, String... environments) {
        Map<String, Long> after = new HashMap<>(before);
        for (String environment : environments) {
            after.merge(environment, 1L, Long::sum);
        }
        return after;
    }

    private void createFlag() throws Exception {
        postAs(mvc, ada, FLAGS, NEW_CHECKOUT).andExpect(status().isCreated());
    }

    @Test
    void everyEnvironmentStartsAtVersionZero() {
        assertThat(versions()).isEqualTo(Map.of("dev", 0L, "staging", 0L, "prod", 0L));
    }

    @Test
    void creatingAFlagBumpsEveryEnvironment() throws Exception {
        Map<String, Long> before = versions();

        createFlag();
        Map<String, Long> afterOne = versions();
        assertThat(afterOne).isEqualTo(bumped(before, "dev", "staging", "prod"));

        postAs(mvc, ada, FLAGS, DARK_MODE).andExpect(status().isCreated());
        assertThat(versions()).isEqualTo(bumped(afterOne, "dev", "staging", "prod"));
    }

    @Test
    void aRefusedCreateBumpsNothing() throws Exception {
        createFlag();
        Map<String, Long> before = versions();

        postAs(mvc, ada, FLAGS, NEW_CHECKOUT).andExpect(status().isConflict());

        assertThat(versions()).isEqualTo(before);
    }

    @Test
    void replacingAConfigBumpsOnlyThatEnvironment() throws Exception {
        createFlag();
        Map<String, Long> before = versions();

        putAs(mvc, ada, DEV, CONFIG_ON).andExpect(status().isOk());

        assertThat(versions()).isEqualTo(bumped(before, "dev"));
    }

    @Test
    void aToggleThatChangesTheStateBumpsOnlyThatEnvironment() throws Exception {
        createFlag();
        Map<String, Long> before = versions();

        postAs(mvc, ada, PROD + "/toggle", TOGGLE_ON).andExpect(status().isOk());

        assertThat(versions()).isEqualTo(bumped(before, "prod"));
    }

    @Test
    void aToggleThatChangesNothingDoesNotBump() throws Exception {
        createFlag();
        postAs(mvc, ada, DEV + "/toggle", TOGGLE_ON).andExpect(status().isOk());
        Map<String, Long> before = versions();

        postAs(mvc, ada, DEV + "/toggle", TOGGLE_ON).andExpect(status().isOk());

        assertThat(versions()).isEqualTo(before);
    }

    @Test
    void aRefusedConfigChangeBumpsNothing() throws Exception {
        createFlag();
        Map<String, Long> before = versions();

        putAs(mvc, ada, DEV, CONFIG_ON, "\"9\"").andExpect(status().is(412));
        putAs(mvc, ada, DEV, "{\"enabled\": 1}").andExpect(status().isBadRequest());
        postAs(mvc, ada, DEV + "/toggle", TOGGLE_ON, "\"9\"").andExpect(status().is(412));

        assertThat(versions()).isEqualTo(before);
    }

    @Test
    void archivingAFlagBumpsEveryEnvironment() throws Exception {
        createFlag();
        Map<String, Long> before = versions();

        archiveAs(mvc, ada, FLAG).andExpect(status().isOk());

        assertThat(versions()).isEqualTo(bumped(before, "dev", "staging", "prod"));
    }

    @Test
    void changingTheNameOrDescriptionBumpsNothing() throws Exception {
        createFlag();
        Map<String, Long> before = versions();

        patchAs(mvc, ada, FLAG, "{\"name\": \"Renamed\"}").andExpect(status().isOk());

        assertThat(versions()).isEqualTo(before);
    }

    @Test
    void aFlagInOneProjectLeavesTheOtherProjectsAlone() throws Exception {
        postAs(mvc, ada, "/v1/orgs/acme/projects", "{\"key\": \"mobile\", \"name\": \"Mobile\"}")
                .andExpect(status().isCreated());
        createFlag();
        Map<String, Long> before = versionsByProject();

        postAs(mvc, ada, "/v1/orgs/acme/projects/mobile/flags", DARK_MODE).andExpect(status().isCreated());

        String mobile = jdbc.sql("SELECT CAST(project_id AS text) FROM flags WHERE key = 'dark-mode'")
                .query(String.class)
                .single();
        assertThat(before.keySet().stream().filter(k -> k.startsWith(mobile)).count())
                .isEqualTo(3L);
        Map<String, Long> expected = new HashMap<>();
        before.forEach((k, v) -> expected.put(k, k.startsWith(mobile) ? v + 1 : v));
        assertThat(versionsByProject()).isEqualTo(expected);
    }

    @Test
    void theBumpCannotRunOutsideATransaction() {
        assertThrows(IllegalTransactionStateException.class, () -> environmentVersions.bumpAll(UUID.randomUUID()));
        assertThrows(IllegalTransactionStateException.class, () -> environmentVersions.bump(UUID.randomUUID()));
    }
}