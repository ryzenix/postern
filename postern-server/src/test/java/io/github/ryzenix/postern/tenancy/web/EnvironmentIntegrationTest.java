package io.github.ryzenix.postern.tenancy.web;

import static io.github.ryzenix.postern.support.TestApi.archiveAs;
import static io.github.ryzenix.postern.support.TestApi.deleteAs;
import static io.github.ryzenix.postern.support.TestApi.getAs;
import static io.github.ryzenix.postern.support.TestApi.postAs;
import static io.github.ryzenix.postern.support.TestApi.putAs;
import static io.github.ryzenix.postern.support.TestApi.signUpAndLogIn;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.ryzenix.postern.TestcontainersConfiguration;
import io.github.ryzenix.postern.shared.web.RequestIdFilter;
import io.github.ryzenix.postern.support.TestApi;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.context.WebApplicationContext;

@Tag("integration")
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class EnvironmentIntegrationTest {

    private static final String PROJECT = "/v1/orgs/acme/projects/web-store";
    private static final String ENVS = PROJECT + "/environments";
    private static final String FLAGS = PROJECT + "/flags";
    private static final String QA = "{\"key\": \"qa\", \"name\": \"QA\"}";
    // off variation "on" and fallthrough "off": the opposite of what a new flag starts with
    private static final String CUSTOM_CONFIG =
            "{\"enabled\": true, \"offVariation\": \"on\", \"rules\": [], \"fallthrough\": {\"variation\": \"off\"}}";

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private RequestIdFilter requestIdFilter;

    @Autowired
    private JdbcClient jdbc;

    private MockMvc mvc;
    private String ada; // OWNER of acme
    private String bob; // EDITOR in acme
    private String cara; // VIEWER in acme

    @BeforeEach
    void setUp() throws Exception {
        mvc = TestApi.mockMvc(context, requestIdFilter);
        ada = signUpAndLogIn(mvc, "ada@example.com");
        bob = signUpAndLogIn(mvc, "bob@example.com");
        cara = signUpAndLogIn(mvc, "cara@example.com");
        postAs(mvc, ada, "/v1/orgs", "{\"slug\": \"acme\", \"name\": \"Acme Inc\"}")
                .andExpect(status().isCreated());
        postAs(mvc, ada, "/v1/orgs/acme/members", "{\"email\": \"bob@example.com\", \"role\": \"EDITOR\"}")
                .andExpect(status().isCreated());
        postAs(mvc, ada, "/v1/orgs/acme/members", "{\"email\": \"cara@example.com\", \"role\": \"VIEWER\"}")
                .andExpect(status().isCreated());
        postAs(mvc, ada, "/v1/orgs/acme/projects", "{\"key\": \"web-store\", \"name\": \"Web Store\"}")
                .andExpect(status().isCreated());
    }

    @AfterEach
    void cleanUp() {
        jdbc.sql("DELETE FROM organizations").update();
        jdbc.sql("DELETE FROM users").update();
    }

    private static String flagJson(String key) {
        return "{\"key\": \"%s\", \"name\": \"Flag\", \"description\": \"A flag\", \"type\": \"BOOLEAN\"}"
                .formatted(key);
    }

    private void createFlag(String key) throws Exception {
        postAs(mvc, ada, FLAGS, flagJson(key)).andExpect(status().isCreated());
    }

    private long environmentCount() {
        return jdbc.sql("SELECT count(*) FROM environments").query(Long.class).single();
    }

    private long configsIn(String environmentKey) {
        return jdbc.sql("SELECT count(*) FROM flag_configs c JOIN environments e ON e.id = c.environment_id"
                        + " WHERE e.key = :key")
                .param("key", environmentKey)
                .query(Long.class)
                .single();
    }

    private long untouchedConfigsIn(String environmentKey) {
        return jdbc.sql("SELECT count(*) FROM flag_configs c JOIN environments e ON e.id = c.environment_id"
                        + " WHERE e.key = :key AND c.enabled = false AND c.version = 1"
                        + " AND jsonb_array_length(c.rules) = 0")
                .param("key", environmentKey)
                .query(Long.class)
                .single();
    }

    private String offVariationIn(String environmentKey) {
        return jdbc.sql("SELECT v.key FROM flag_configs c JOIN environments e ON e.id = c.environment_id"
                        + " JOIN variations v ON v.id = c.off_variation_id WHERE e.key = :key")
                .param("key", environmentKey)
                .query(String.class)
                .single();
    }

    private String fallthroughIn(String environmentKey) {
        return jdbc.sql("SELECT c.fallthrough ->> 'variation' FROM flag_configs c"
                        + " JOIN environments e ON e.id = c.environment_id WHERE e.key = :key")
                .param("key", environmentKey)
                .query(String.class)
                .single();
    }

    // ---- adding an environment ----

    @Test
    void anOwnerAddsAnEnvironment() throws Exception {
        postAs(mvc, ada, ENVS, QA)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.key").value("qa"))
                .andExpect(jsonPath("$.name").value("QA"))
                .andExpect(jsonPath("$.configVersion").value(0));

        getAs(mvc, cara, ENVS)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(4))
                .andExpect(jsonPath("$[0].key").value("dev"))
                .andExpect(jsonPath("$[3].key").value("qa"));
    }

    @Test
    void anEditorCannotAddOrRemoveAnEnvironment() throws Exception {
        postAs(mvc, bob, ENVS, QA)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        deleteAs(mvc, bob, ENVS + "/dev")
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));

        assertThat(environmentCount()).isEqualTo(3L);
    }

    @Test
    void aTakenKeyIsRejected() throws Exception {
        postAs(mvc, ada, ENVS, QA).andExpect(status().isCreated());

        postAs(mvc, ada, ENVS, QA)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("KEY_TAKEN"));
        postAs(mvc, ada, ENVS, "{\"key\": \"dev\", \"name\": \"Again\"}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("KEY_TAKEN"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"Qa", "-qa", "q", "has space"})
    void anInvalidKeyIsRejected(String key) throws Exception {
        postAs(mvc, ada, ENVS, "{\"key\": \"%s\", \"name\": \"QA\"}".formatted(key))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors[0].field").value("key"));
    }

    @Test
    void aBlankNameIsRejected() throws Exception {
        postAs(mvc, ada, ENVS, "{\"key\": \"qa\", \"name\": \" \"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("name"));
    }

    @Test
    void aProjectHasAtMostTenEnvironments() throws Exception {
        for (int i = 1; i <= 7; i++) {
            postAs(mvc, ada, ENVS, "{\"key\": \"env-%d\", \"name\": \"Env\"}".formatted(i))
                    .andExpect(status().isCreated());
        }

        postAs(mvc, ada, ENVS, "{\"key\": \"env-8\", \"name\": \"Env\"}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ENVIRONMENT_LIMIT"));

        assertThat(environmentCount()).isEqualTo(10L);
    }

    // ---- the configs of a new environment ----

    @Test
    void aNewEnvironmentGetsADisabledConfigForEveryFlagArchivedOnesIncluded() throws Exception {
        createFlag("new-checkout");
        createFlag("dark-mode");
        archiveAs(mvc, ada, FLAGS + "/dark-mode").andExpect(status().isOk());

        postAs(mvc, ada, ENVS, QA).andExpect(status().isCreated());

        assertThat(configsIn("qa")).isEqualTo(2L);
        assertThat(untouchedConfigsIn("qa")).isEqualTo(2L);
    }

    @Test
    void theNewConfigsCopyTheOffVariationAndFallthroughButNotTheSwitchOrTheRules() throws Exception {
        createFlag("new-checkout");
        putAs(mvc, ada, FLAGS + "/new-checkout/environments/dev", CUSTOM_CONFIG).andExpect(status().isOk());

        postAs(mvc, ada, ENVS, QA).andExpect(status().isCreated());

        assertThat(offVariationIn("qa")).isEqualTo("on");
        assertThat(fallthroughIn("qa")).isEqualTo("off");
        assertThat(untouchedConfigsIn("qa")).isEqualTo(1L);
    }

    @Test
    void aFlagCreatedAfterwardsAlsoGetsAConfigInTheNewEnvironment() throws Exception {
        postAs(mvc, ada, ENVS, QA).andExpect(status().isCreated());

        createFlag("new-checkout");

        assertThat(configsIn("qa")).isEqualTo(1L);
        getAs(mvc, cara, FLAGS + "/new-checkout/environments/qa").andExpect(status().isOk());
    }

    // ---- removing an environment ----

    @Test
    void anOwnerRemovesAnEnvironmentWithItsConfigsAndSdkKeys() throws Exception {
        createFlag("new-checkout");
        postAs(mvc, ada, ENVS, QA).andExpect(status().isCreated());
        postAs(mvc, ada, ENVS + "/qa/sdk-keys", "{\"name\": \"checkout\", \"type\": \"SERVER\"}")
                .andExpect(status().isCreated());
        assertThat(configsIn("qa")).isEqualTo(1L);

        deleteAs(mvc, ada, ENVS + "/qa").andExpect(status().isNoContent());

        getAs(mvc, cara, ENVS).andExpect(jsonPath("$.length()").value(3));
        assertThat(configsIn("qa")).isZero();
        assertThat(jdbc.sql("SELECT count(*) FROM sdk_keys").query(Long.class).single())
                .isZero();
        assertThat(configsIn("dev")).isEqualTo(1L); // the other environments are untouched
    }

    @Test
    void theLastEnvironmentCannotBeRemoved() throws Exception {
        deleteAs(mvc, ada, ENVS + "/staging").andExpect(status().isNoContent());
        deleteAs(mvc, ada, ENVS + "/prod").andExpect(status().isNoContent());

        deleteAs(mvc, ada, ENVS + "/dev")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("LAST_ENVIRONMENT"));

        assertThat(environmentCount()).isEqualTo(1L);
    }

    @Test
    void anUnknownEnvironmentIsNotFound() throws Exception {
        deleteAs(mvc, ada, ENVS + "/ghost")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("Environment not found."));
    }

    @Test
    void aRemovedKeyCanBeUsedAgain() throws Exception {
        postAs(mvc, ada, ENVS, QA).andExpect(status().isCreated());
        deleteAs(mvc, ada, ENVS + "/qa").andExpect(status().isNoContent());

        postAs(mvc, ada, ENVS, QA).andExpect(status().isCreated());

        assertThat(environmentCount()).isEqualTo(4L);
    }
}