package io.github.ryzenix.postern.flags.web;

import static io.github.ryzenix.postern.support.TestApi.getAs;
import static io.github.ryzenix.postern.support.TestApi.postAs;
import static io.github.ryzenix.postern.support.TestApi.putAs;
import static io.github.ryzenix.postern.support.TestApi.signUpAndLogIn;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.ryzenix.postern.TestcontainersConfiguration;
import io.github.ryzenix.postern.shared.web.RequestIdFilter;
import io.github.ryzenix.postern.support.TestApi;
import java.util.Map;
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

@Tag("integration")
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class FlagConfigIntegrationTest {

    private static final String PROJECT = "/v1/orgs/acme/projects/web-store";
    private static final String FLAGS = PROJECT + "/flags";
    private static final String DEV = FLAGS + "/new-checkout/environments/dev";
    private static final String PROD = FLAGS + "/new-checkout/environments/prod";

    private static final String CONFIG = """
            {"enabled": true, "offVariation": "off",
             "rules": [{"id": "r1", "description": "Café users",
                        "conditions": {"attribute": "country", "operator": "IN", "values": ["IN"]},
                        "serve": {"variation": "on"}}],
             "fallthrough": {"variation": "off"}}""";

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
    private String dan; // not a member of acme

    @BeforeEach
    void setUp() throws Exception {
        mvc = TestApi.mockMvc(context, requestIdFilter);
        ada = signUpAndLogIn(mvc, "ada@example.com");
        bob = signUpAndLogIn(mvc, "bob@example.com");
        cara = signUpAndLogIn(mvc, "cara@example.com");
        dan = signUpAndLogIn(mvc, "dan@example.com");
        postAs(mvc, ada, "/v1/orgs", "{\"slug\": \"acme\", \"name\": \"Acme Inc\"}")
                .andExpect(status().isCreated());
        postAs(mvc, ada, "/v1/orgs/acme/members", "{\"email\": \"bob@example.com\", \"role\": \"EDITOR\"}")
                .andExpect(status().isCreated());
        postAs(mvc, ada, "/v1/orgs/acme/members", "{\"email\": \"cara@example.com\", \"role\": \"VIEWER\"}")
                .andExpect(status().isCreated());
        postAs(mvc, ada, "/v1/orgs/acme/projects", "{\"key\": \"web-store\", \"name\": \"Web Store\"}")
                .andExpect(status().isCreated());
        postAs(mvc, ada, FLAGS, "{\"key\": \"new-checkout\", \"name\": \"New checkout\", \"type\": \"BOOLEAN\"}")
                .andExpect(status().isCreated());
    }

    @AfterEach
    void cleanUp() {
        jdbc.sql("DELETE FROM organizations").update();
        jdbc.sql("DELETE FROM users").update();
    }

    private Map<String, Object> configRow(String flagKey, String environment) {
        return jdbc.sql("""
                        SELECT c.enabled, c.version, v.key AS off_variation, CAST(c.rules AS text) AS rules
                        FROM flag_configs c
                        JOIN flags f ON f.id = c.flag_id
                        JOIN environments e ON e.id = c.environment_id
                        JOIN variations v ON v.id = c.off_variation_id
                        WHERE f.key = :flag AND e.key = :environment""")
                .param("flag", flagKey)
                .param("environment", environment)
                .query()
                .listOfRows()
                .getFirst();
    }

    private void archiveTheFlag() {
        jdbc.sql("UPDATE flags SET archived_at = now() WHERE key = 'new-checkout'").update();
    }

    // ---- reading ----

    @Test
    void aNewFlagHasADisabledConfigInEveryEnvironment() throws Exception {
        getAs(mvc, cara, DEV)
                .andExpect(status().isOk())
                .andExpect(header().string("ETag", "\"1\""))
                .andExpect(jsonPath("$.environment").value("dev"))
                .andExpect(jsonPath("$.enabled").value(false))
                .andExpect(jsonPath("$.offVariation").value("off"))
                .andExpect(jsonPath("$.rules.length()").value(0))
                .andExpect(jsonPath("$.fallthrough.variation").value("on"))
                .andExpect(jsonPath("$.version").value(1));
        getAs(mvc, cara, PROD).andExpect(jsonPath("$.environment").value("prod"));
    }

    @Test
    void eachEnvironmentHasItsOwnConfig() throws Exception {
        putAs(mvc, bob, DEV, CONFIG).andExpect(status().isOk());

        getAs(mvc, cara, PROD)
                .andExpect(jsonPath("$.enabled").value(false))
                .andExpect(jsonPath("$.rules.length()").value(0))
                .andExpect(jsonPath("$.version").value(1));
    }

    @Test
    void anUnknownEnvironmentIsNotFound() throws Exception {
        getAs(mvc, cara, FLAGS + "/new-checkout/environments/nope")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("Environment not found."));
    }

    @Test
    void anUnknownFlagIsNotFound() throws Exception {
        getAs(mvc, cara, FLAGS + "/nope/environments/dev")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("Flag not found."));
    }

    @Test
    void aFlagWithoutAConfigInTheEnvironmentIsNotFound() throws Exception {
        // Known gap: an environment created later has no configs for the flags that already exist.
        jdbc.sql("DELETE FROM flag_configs").update();

        getAs(mvc, cara, DEV)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("The flag has no config in this environment."));
        putAs(mvc, bob, DEV, CONFIG).andExpect(status().isNotFound());
    }

    // ---- replacing ----

    @Test
    void anEditorReplacesTheConfigAndItIsReadBackAsSent() throws Exception {
        putAs(mvc, bob, DEV, CONFIG)
                .andExpect(status().isOk())
                .andExpect(header().string("ETag", "\"2\""))
                .andExpect(jsonPath("$.enabled").value(true))
                .andExpect(jsonPath("$.version").value(2))
                .andExpect(jsonPath("$.rules.length()").value(1))
                .andExpect(jsonPath("$.rules[0].id").value("r1"));

        // the text went in as UTF-8: the database holds the accented letter
        assertThat(configRow("new-checkout", "dev").get("rules").toString()).contains("Café users");
        getAs(mvc, cara, DEV)
                .andExpect(jsonPath("$.rules[0].description").value("Café users"))
                .andExpect(jsonPath("$.rules[0].conditions.attribute").value("country"))
                .andExpect(jsonPath("$.rules[0].conditions.values[0]").value("IN"))
                .andExpect(jsonPath("$.rules[0].serve.variation").value("on"))
                .andExpect(jsonPath("$.fallthrough.variation").value("off"));
    }

    @Test
    void theChosenOffVariationIsStored() throws Exception {
        String json = CONFIG.replace("\"offVariation\": \"off\"", "\"offVariation\": \"on\"");

        putAs(mvc, bob, DEV, json).andExpect(status().isOk()).andExpect(jsonPath("$.offVariation").value("on"));

        assertThat(configRow("new-checkout", "dev").get("off_variation")).isEqualTo("on");
    }

    @Test
    void aConfigCanBeReplacedMoreThanOnce() throws Exception {
        putAs(mvc, bob, DEV, CONFIG).andExpect(jsonPath("$.version").value(2));

        putAs(mvc, bob, DEV, CONFIG.replace("\"enabled\": true", "\"enabled\": false"))
                .andExpect(status().isOk())
                .andExpect(header().string("ETag", "\"3\""))
                .andExpect(jsonPath("$.enabled").value(false))
                .andExpect(jsonPath("$.version").value(3));
    }

    @Test
    void aViewerCannotReplaceTheConfig() throws Exception {
        putAs(mvc, cara, DEV, CONFIG)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));

        assertThat(configRow("new-checkout", "dev").get("version")).isEqualTo(1L);
    }

    @Test
    void aNonMemberCannotReplaceTheConfig() throws Exception {
        putAs(mvc, dan, DEV, CONFIG)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("Organization not found."));
    }

    @Test
    void aBadConfigListsEveryProblem() throws Exception {
        String bad = """
                {"enabled": "yes", "offVariation": "maybe", "rules": [], "fallthrough": {"variation": "nope"}}""";

        putAs(mvc, bob, DEV, bad)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_CONFIG"))
                .andExpect(jsonPath("$.errors.length()").value(3))
                .andExpect(jsonPath("$.errors[0].field").value("$.enabled"))
                .andExpect(jsonPath("$.errors[0].message").value("must be true or false"))
                .andExpect(jsonPath("$.errors[1].field").value("$.offVariation"))
                .andExpect(jsonPath("$.errors[1].message").value("unknown variation 'maybe'"))
                .andExpect(jsonPath("$.errors[2].field").value("$.fallthrough.variation"))
                .andExpect(jsonPath("$.errors[2].message").value("unknown variation 'nope'"));
    }

    @Test
    void aBadConfigLeavesTheStoredConfigAlone() throws Exception {
        putAs(mvc, bob, DEV, "{\"enabled\": true}").andExpect(status().isBadRequest());

        Map<String, Object> row = configRow("new-checkout", "dev");
        assertThat(row.get("enabled")).isEqualTo(false);
        assertThat(row.get("version")).isEqualTo(1L);
        assertThat(row.get("rules")).isEqualTo("[]");
    }

    @Test
    void textThatIsNotJsonIsRefused() throws Exception {
        putAs(mvc, bob, DEV, "{ nope")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_CONFIG"))
                .andExpect(jsonPath("$.errors[0].field").value("$"))
                .andExpect(jsonPath("$.errors[0].message").value("is not valid JSON"));
    }

    @Test
    void aConfigOverSixtyFourKilobytesIsRefused() throws Exception {
        putAs(mvc, bob, DEV, CONFIG + " ".repeat(70_000))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("$"))
                .andExpect(jsonPath("$.errors[0].message").value("the config is larger than 64 KB"));
    }

    @Test
    void aConfigUsesTheVariationsOfItsOwnFlag() throws Exception {
        String banner = """
                {"key": "banner", "name": "Banner", "type": "STRING",
                 "variations": [{"key": "hello", "name": "Hello", "value": "Hello!"},
                                {"key": "hi", "name": "Hi", "value": "Hi!"}],
                 "offVariation": "hello", "fallthroughVariation": "hi"}""";
        postAs(mvc, bob, FLAGS, banner).andExpect(status().isCreated());
        String bannerDev = FLAGS + "/banner/environments/dev";

        putAs(mvc, bob, bannerDev, """
                        {"enabled": true, "offVariation": "hello", "rules": [], "fallthrough": {"variation": "hi"}}""")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.offVariation").value("hello"));
        // the on/off config of the boolean flag does not fit this flag
        putAs(mvc, bob, bannerDev, CONFIG)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_CONFIG"))
                .andExpect(jsonPath("$.errors[0].field").value("$.offVariation"));
    }

    @Test
    void anArchivedFlagCannotHaveItsConfigReplaced() throws Exception {
        archiveTheFlag();

        putAs(mvc, bob, DEV, CONFIG)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("FLAG_ARCHIVED"));

        assertThat(configRow("new-checkout", "dev").get("version")).isEqualTo(1L);
        getAs(mvc, cara, DEV).andExpect(status().isOk());
    }

    // ---- toggling ----

    @Test
    void anEditorTurnsAFlagOnInOneEnvironment() throws Exception {
        postAs(mvc, bob, DEV + "/toggle", "{\"enabled\": true}")
                .andExpect(status().isOk())
                .andExpect(header().string("ETag", "\"2\""))
                .andExpect(jsonPath("$.enabled").value(true))
                .andExpect(jsonPath("$.version").value(2));

        getAs(mvc, cara, PROD)
                .andExpect(jsonPath("$.enabled").value(false))
                .andExpect(jsonPath("$.version").value(1));
    }

    @Test
    void togglingToTheStateItAlreadyHasChangesNothing() throws Exception {
        postAs(mvc, bob, DEV + "/toggle", "{\"enabled\": true}").andExpect(jsonPath("$.version").value(2));

        postAs(mvc, bob, DEV + "/toggle", "{\"enabled\": true}")
                .andExpect(status().isOk())
                .andExpect(header().string("ETag", "\"2\""))
                .andExpect(jsonPath("$.version").value(2));
        // a config that is already off stays at version 1 when switched off
        postAs(mvc, bob, PROD + "/toggle", "{\"enabled\": false}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(1));
    }

    @Test
    void togglingKeepsTheRules() throws Exception {
        putAs(mvc, bob, DEV, CONFIG).andExpect(status().isOk());

        postAs(mvc, bob, DEV + "/toggle", "{\"enabled\": false}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(false))
                .andExpect(jsonPath("$.version").value(3))
                .andExpect(jsonPath("$.rules.length()").value(1))
                .andExpect(jsonPath("$.fallthrough.variation").value("off"));
    }

    @Test
    void aViewerCannotToggle() throws Exception {
        postAs(mvc, cara, DEV + "/toggle", "{\"enabled\": true}")
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));

        assertThat(configRow("new-checkout", "dev").get("enabled")).isEqualTo(false);
    }

    @Test
    void theToggleNeedsTheEnabledField() throws Exception {
        postAs(mvc, bob, DEV + "/toggle", "{}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    void anArchivedFlagCannotBeToggled() throws Exception {
        archiveTheFlag();

        postAs(mvc, bob, DEV + "/toggle", "{\"enabled\": true}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("FLAG_ARCHIVED"));

        assertThat(configRow("new-checkout", "dev").get("enabled")).isEqualTo(false);
    }

    // ---- other tenants ----

    @Test
    void aConfigCannotBeReachedThroughAnotherOrganization() throws Exception {
        postAs(mvc, dan, "/v1/orgs", "{\"slug\": \"dans-co\", \"name\": \"Dans Co\"}")
                .andExpect(status().isCreated());
        postAs(mvc, dan, "/v1/orgs/dans-co/projects", "{\"key\": \"web-store\", \"name\": \"Web Store\"}")
                .andExpect(status().isCreated());
        String theirs = "/v1/orgs/dans-co/projects/web-store/flags/new-checkout/environments/dev";

        // his own project has no such flag
        getAs(mvc, dan, theirs).andExpect(status().isNotFound()).andExpect(jsonPath("$.detail").value("Flag not found."));
        putAs(mvc, dan, theirs, CONFIG).andExpect(status().isNotFound());
        postAs(mvc, dan, theirs + "/toggle", "{\"enabled\": true}").andExpect(status().isNotFound());
        // acme's URL: he is not a member
        getAs(mvc, dan, DEV).andExpect(status().isNotFound()).andExpect(jsonPath("$.detail").value("Organization not found."));

        assertThat(configRow("new-checkout", "dev").get("version")).isEqualTo(1L);
    }
}