package io.github.ryzenix.postern.flags.web;

import static io.github.ryzenix.postern.support.TestApi.getAs;
import static io.github.ryzenix.postern.support.TestApi.postAs;
import static io.github.ryzenix.postern.support.TestApi.signUpAndLogIn;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.ryzenix.postern.TestcontainersConfiguration;
import io.github.ryzenix.postern.shared.web.RequestIdFilter;
import io.github.ryzenix.postern.support.TestApi;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.context.WebApplicationContext;

@Tag("integration")
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class FlagIntegrationTest {

    private static final String PROJECT = "/v1/orgs/acme/projects/web-store";
    private static final String FLAGS = PROJECT + "/flags";

    private static final String NEW_CHECKOUT = """
            {"key": "new-checkout", "name": "New checkout",
             "description": "Shows the new checkout", "type": "BOOLEAN"}""";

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
    }

    @AfterEach
    void cleanUp() {
        jdbc.sql("DELETE FROM organizations").update();
        jdbc.sql("DELETE FROM users").update();
    }

    private static String booleanFlag(String key) {
        return "{\"key\": \"%s\", \"name\": \"Flag %s\", \"type\": \"BOOLEAN\"}".formatted(key, key);
    }

    private void createFlag(String token, String path, String body) throws Exception {
        postAs(mvc, token, path, body).andExpect(status().isCreated());
    }

    private long count(String table) {
        return jdbc.sql("SELECT count(*) FROM " + table).query(Long.class).single();
    }

    // ---- creating ----

    @Test
    void anEditorCreatesABooleanFlag() throws Exception {
        postAs(mvc, bob, FLAGS, NEW_CHECKOUT)
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", FLAGS + "/new-checkout"))
                .andExpect(header().string("ETag", "\"1\""))
                .andExpect(jsonPath("$.key").value("new-checkout"))
                .andExpect(jsonPath("$.name").value("New checkout"))
                .andExpect(jsonPath("$.description").value("Shows the new checkout"))
                .andExpect(jsonPath("$.type").value("BOOLEAN"))
                .andExpect(jsonPath("$.version").value(1))
                .andExpect(jsonPath("$.archivedAt").doesNotExist())
                .andExpect(jsonPath("$.variations.length()").value(2))
                .andExpect(jsonPath("$.variations[0].key").value("on"))
                .andExpect(jsonPath("$.variations[0].value").value(true))
                .andExpect(jsonPath("$.variations[1].key").value("off"))
                .andExpect(jsonPath("$.variations[1].value").value(false));
    }

    @Test
    void creatingAFlagAddsADisabledConfigToEveryEnvironment() throws Exception {
        createFlag(bob, FLAGS, NEW_CHECKOUT);

        List<Map<String, Object>> configs = jdbc.sql("""
                        SELECT e.key AS environment, c.enabled, c.version, v.key AS off_variation,
                               c.fallthrough ->> 'variation' AS fallthrough, c.rules::text AS rules
                        FROM flag_configs c
                        JOIN environments e ON e.id = c.environment_id
                        JOIN variations v ON v.id = c.off_variation_id
                        ORDER BY e.key""")
                .query()
                .listOfRows();

        assertThat(configs).extracting(row -> row.get("environment")).containsExactly("dev", "prod", "staging");
        assertThat(configs).allSatisfy(row -> {
            assertThat(row.get("enabled")).isEqualTo(false);
            assertThat(row.get("version")).isEqualTo(1L);
            assertThat(row.get("off_variation")).isEqualTo("off");
            assertThat(row.get("fallthrough")).isEqualTo("on");
            assertThat(row.get("rules")).isEqualTo("[]");
        });
    }

    @Test
    void aStringFlagKeepsItsOwnVariationsAndChoices() throws Exception {
        String body = """
                {"key": "banner", "name": "Banner", "type": "STRING",
                 "variations": [
                   {"key": "hello", "name": "Hello", "value": "Hello!"},
                   {"key": "hi", "name": "Hi", "value": "Hi!"}],
                 "offVariation": "hello", "fallthroughVariation": "hi"}""";

        postAs(mvc, bob, FLAGS, body)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.type").value("STRING"))
                .andExpect(jsonPath("$.variations.length()").value(2))
                .andExpect(jsonPath("$.variations[0].key").value("hello"))
                .andExpect(jsonPath("$.variations[0].value").value("Hello!"))
                .andExpect(jsonPath("$.variations[1].key").value("hi"))
                .andExpect(jsonPath("$.variations[1].value").value("Hi!"));

        List<Map<String, Object>> choices = jdbc.sql("""
                        SELECT DISTINCT v.key AS off_variation, c.fallthrough ->> 'variation' AS fallthrough
                        FROM flag_configs c JOIN variations v ON v.id = c.off_variation_id""")
                .query()
                .listOfRows();
        assertThat(choices).hasSize(1);
        assertThat(choices.get(0).get("off_variation")).isEqualTo("hello");
        assertThat(choices.get(0).get("fallthrough")).isEqualTo("hi");
    }

    @Test
    void aJsonFlagStoresAnObjectValueAndReadsItBack() throws Exception {
        String body = """
                {"key": "limits", "name": "Limits", "type": "JSON",
                 "variations": [
                   {"key": "small", "name": "Small", "value": {"limit": 5, "tags": ["a"]}},
                   {"key": "large", "name": "Large", "value": {"limit": 50, "tags": []}}],
                 "offVariation": "small", "fallthroughVariation": "large"}""";

        postAs(mvc, bob, FLAGS, body)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.variations[0].value.limit").value(5))
                .andExpect(jsonPath("$.variations[0].value.tags[0]").value("a"));

        getAs(mvc, cara, FLAGS + "/limits")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.variations[0].value.limit").value(5))
                .andExpect(jsonPath("$.variations[0].value.tags[0]").value("a"))
                .andExpect(jsonPath("$.variations[1].value.limit").value(50))
                .andExpect(jsonPath("$.variations[1].value.tags.length()").value(0));
    }

    @Test
    void aViewerCannotCreateAFlag() throws Exception {
        postAs(mvc, cara, FLAGS, NEW_CHECKOUT)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));

        assertThat(count("flags")).isZero();
    }

    @Test
    void aNonMemberCannotCreateAFlag() throws Exception {
        postAs(mvc, dan, FLAGS, NEW_CHECKOUT)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("Organization not found."));

        assertThat(count("flags")).isZero();
    }

    @Test
    void aDuplicateKeyIsRefused() throws Exception {
        createFlag(bob, FLAGS, NEW_CHECKOUT);

        postAs(mvc, bob, FLAGS, NEW_CHECKOUT)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("KEY_TAKEN"));

        assertThat(count("flags")).isEqualTo(1L);
    }

    @Test
    void theSameKeyCanBeUsedInAnotherProject() throws Exception {
        postAs(mvc, ada, "/v1/orgs/acme/projects", "{\"key\": \"api\", \"name\": \"API\"}")
                .andExpect(status().isCreated());
        createFlag(bob, FLAGS, NEW_CHECKOUT);

        createFlag(bob, "/v1/orgs/acme/projects/api/flags", NEW_CHECKOUT);

        assertThat(count("flags")).isEqualTo(2L);
    }

    // ---- refusing bad requests ----

    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            value = {
                "{\"key\":\"ab\",\"name\":\"N\",\"type\":\"STRING\"}|INVALID_VARIATIONS",
                "{\"key\":\"ab\",\"name\":\"N\",\"type\":\"BOOLEAN\",\"offVariation\":\"off\"}|INVALID_VARIATIONS",
                "{\"key\":\"ab\",\"name\":\"N\",\"type\":\"STRING\",\"variations\":[{\"key\":\"x\",\"name\":\"X\",\"value\":5},{\"key\":\"y\",\"name\":\"Y\",\"value\":6}],\"offVariation\":\"x\",\"fallthroughVariation\":\"y\"}|INVALID_VARIATION_VALUE",
                "{\"key\":\"ab\",\"name\":\"N\",\"type\":\"STRING\",\"variations\":[{\"key\":\"x\",\"name\":\"X\",\"value\":\"a\"},{\"key\":\"y\",\"name\":\"Y\",\"value\":\"b\"}],\"offVariation\":\"nope\",\"fallthroughVariation\":\"y\"}|UNKNOWN_VARIATION",
                "{\"key\":\"ab\",\"name\":\"N\",\"type\":\"STRING\",\"variations\":[{\"key\":\"x\",\"name\":\"X\",\"value\":\"a\"}],\"offVariation\":\"x\",\"fallthroughVariation\":\"x\"}|INVALID_VARIATIONS",
                "{\"key\":\"ab\",\"name\":\"N\",\"type\":\"STRING\",\"variations\":[{\"key\":\"x\",\"name\":\"X\",\"value\":\"a\"},{\"key\":\"x\",\"name\":\"X\",\"value\":\"b\"}],\"offVariation\":\"x\",\"fallthroughVariation\":\"x\"}|INVALID_VARIATIONS",
                "{\"name\":\"N\",\"type\":\"BOOLEAN\"}|VALIDATION_FAILED",
                "{\"key\":\"Bad Key\",\"name\":\"N\",\"type\":\"BOOLEAN\"}|VALIDATION_FAILED",
                "{\"key\":\"ab\",\"name\":\"  \",\"type\":\"BOOLEAN\"}|VALIDATION_FAILED",
                "{\"key\":\"ab\",\"name\":\"N\"}|VALIDATION_FAILED"
            })
    void aBadFlagIsRefusedWithItsCode(String body, String code) throws Exception {
        postAs(mvc, bob, FLAGS, body)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(code));
    }

    @Test
    void anUnknownTypeIsRefused() throws Exception {
        postAs(mvc, bob, FLAGS, "{\"key\": \"ab\", \"name\": \"N\", \"type\": \"DATE\"}")
                .andExpect(status().isBadRequest());
    }

    @Test
    void aNullValueIsRefused() throws Exception {
        String body = """
                {"key": "ab", "name": "N", "type": "STRING",
                 "variations": [{"key": "x", "name": "X", "value": null}, {"key": "y", "name": "Y", "value": "b"}],
                 "offVariation": "x", "fallthroughVariation": "y"}""";

        postAs(mvc, bob, FLAGS, body).andExpect(status().isBadRequest());
    }

    @Test
    void aRefusedFlagLeavesNothingBehind() throws Exception {
        postAs(mvc, bob, FLAGS, "{\"key\": \"ab\", \"name\": \"N\", \"type\": \"STRING\"}")
                .andExpect(status().isBadRequest());

        assertThat(count("flags")).isZero();
        assertThat(count("variations")).isZero();
        assertThat(count("flag_configs")).isZero();
    }

    // ---- reading one ----

    @Test
    void aViewerReadsAFlagAndGetsItsVersionAsETag() throws Exception {
        createFlag(ada, FLAGS, NEW_CHECKOUT);

        getAs(mvc, cara, FLAGS + "/new-checkout")
                .andExpect(status().isOk())
                .andExpect(header().string("ETag", "\"1\""))
                .andExpect(jsonPath("$.key").value("new-checkout"))
                .andExpect(jsonPath("$.type").value("BOOLEAN"))
                .andExpect(jsonPath("$.version").value(1))
                .andExpect(jsonPath("$.variations.length()").value(2));
    }

    @Test
    void anUnknownFlagIsNotFound() throws Exception {
        getAs(mvc, cara, FLAGS + "/nope")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"))
                .andExpect(jsonPath("$.detail").value("Flag not found."));
    }

    // ---- listing ----

    @Test
    void flagsAreListedByKeyAndPaged() throws Exception {
        createFlag(ada, FLAGS, booleanFlag("zeta"));
        createFlag(ada, FLAGS, booleanFlag("alpha"));
        createFlag(ada, FLAGS, booleanFlag("mid"));

        getAs(mvc, cara, FLAGS)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(3))
                .andExpect(jsonPath("$.items.length()").value(3))
                .andExpect(jsonPath("$.items[0].key").value("alpha"))
                .andExpect(jsonPath("$.items[1].key").value("mid"))
                .andExpect(jsonPath("$.items[2].key").value("zeta"))
                .andExpect(jsonPath("$.items[0].variations.length()").value(2));
        getAs(mvc, cara, FLAGS + "?page=0&size=2")
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[1].key").value("mid"))
                .andExpect(jsonPath("$.totalItems").value(3));
        getAs(mvc, cara, FLAGS + "?page=1&size=2")
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].key").value("zeta"));
    }

    @Test
    void aBadPageIsRefused() throws Exception {
        getAs(mvc, cara, FLAGS + "?size=0")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_PAGE"));
    }

    @Test
    void eachProjectListsOnlyItsOwnFlags() throws Exception {
        postAs(mvc, ada, "/v1/orgs/acme/projects", "{\"key\": \"api\", \"name\": \"API\"}")
                .andExpect(status().isCreated());
        createFlag(ada, FLAGS, NEW_CHECKOUT);

        getAs(mvc, cara, "/v1/orgs/acme/projects/api/flags")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(0))
                .andExpect(jsonPath("$.items.length()").value(0));
    }

    @Test
    void archivedFlagsAreHiddenFromTheListButNotFromGet() throws Exception {
        createFlag(ada, FLAGS, booleanFlag("old"));
        createFlag(ada, FLAGS, booleanFlag("current"));
        jdbc.sql("UPDATE flags SET archived_at = now() WHERE key = 'old'").update();

        getAs(mvc, cara, FLAGS)
                .andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].key").value("current"));
        getAs(mvc, cara, FLAGS + "?includeArchived=true")
                .andExpect(jsonPath("$.totalItems").value(2));
        getAs(mvc, cara, FLAGS + "/old")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.archivedAt").isNotEmpty());
    }

    // ---- other tenants ----

    @Test
    void aFlagCannotBeReachedThroughAnotherOrganization() throws Exception {
        createFlag(ada, FLAGS, NEW_CHECKOUT);
        postAs(mvc, dan, "/v1/orgs", "{\"slug\": \"dans-co\", \"name\": \"Dans Co\"}")
                .andExpect(status().isCreated());
        postAs(mvc, dan, "/v1/orgs/dans-co/projects", "{\"key\": \"web-store\", \"name\": \"Web Store\"}")
                .andExpect(status().isCreated());

        // acme's URL: dan is not a member
        getAs(mvc, dan, FLAGS + "/new-checkout")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("Organization not found."));
        // his own organization has a project with the same key, but not acme's flag
        getAs(mvc, dan, "/v1/orgs/dans-co/projects/web-store/flags/new-checkout")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("Flag not found."));
        getAs(mvc, dan, "/v1/orgs/dans-co/projects/web-store/flags")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(0));
    }
}