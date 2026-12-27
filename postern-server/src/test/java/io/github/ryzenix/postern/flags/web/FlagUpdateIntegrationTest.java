package io.github.ryzenix.postern.flags.web;

import static io.github.ryzenix.postern.support.TestApi.getAs;
import static io.github.ryzenix.postern.support.TestApi.patchAs;
import static io.github.ryzenix.postern.support.TestApi.postAs;
import static io.github.ryzenix.postern.support.TestApi.signUpAndLogIn;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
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
class FlagUpdateIntegrationTest {

    private static final String FLAGS = "/v1/orgs/acme/projects/web-store/flags";
    private static final String FLAG = FLAGS + "/new-checkout";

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
        postAs(mvc, ada, FLAGS, NEW_CHECKOUT).andExpect(status().isCreated());
    }

    @AfterEach
    void cleanUp() {
        jdbc.sql("DELETE FROM organizations").update();
        jdbc.sql("DELETE FROM users").update();
    }

    private long count(String table) {
        return jdbc.sql("SELECT count(*) FROM " + table).query(Long.class).single();
    }

    private String storedName() {
        return jdbc.sql("SELECT name FROM flags WHERE key = 'new-checkout'").query(String.class).single();
    }

    // ---- changing details ----

    @Test
    void anEditorRenamesAFlag() throws Exception {
        patchAs(mvc, bob, FLAG, "{\"name\": \"Renamed\"}")
                .andExpect(status().isOk())
                .andExpect(header().string("ETag", "\"2\""))
                .andExpect(jsonPath("$.key").value("new-checkout"))
                .andExpect(jsonPath("$.name").value("Renamed"))
                .andExpect(jsonPath("$.description").value("Shows the new checkout"))
                .andExpect(jsonPath("$.version").value(2))
                .andExpect(jsonPath("$.variations.length()").value(2));

        getAs(mvc, cara, FLAG)
                .andExpect(jsonPath("$.name").value("Renamed"))
                .andExpect(jsonPath("$.version").value(2));
    }

    @Test
    void aDescriptionCanBeChangedAndCleared() throws Exception {
        patchAs(mvc, bob, FLAG, "{\"description\": \"New text\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("New checkout"))
                .andExpect(jsonPath("$.description").value("New text"))
                .andExpect(jsonPath("$.version").value(2));

        patchAs(mvc, bob, FLAG, "{\"description\": \"\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.description").value(""))
                .andExpect(jsonPath("$.version").value(3));
    }

    @Test
    void aChangeMovesUpdatedAtForward() throws Exception {
        String sameMoment = "SELECT updated_at = created_at FROM flags WHERE key = 'new-checkout'";
        String later = "SELECT updated_at > created_at FROM flags WHERE key = 'new-checkout'";
        assertThat(jdbc.sql(sameMoment).query(Boolean.class).single()).isTrue();

        patchAs(mvc, bob, FLAG, "{\"name\": \"Renamed\"}").andExpect(status().isOk());

        assertThat(jdbc.sql(later).query(Boolean.class).single()).isTrue();
    }

    @Test
    void aViewerCannotChangeAFlag() throws Exception {
        patchAs(mvc, cara, FLAG, "{\"name\": \"Renamed\"}")
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));

        assertThat(storedName()).isEqualTo("New checkout");
    }

    @Test
    void aNonMemberCannotChangeAFlag() throws Exception {
        patchAs(mvc, dan, FLAG, "{\"name\": \"Renamed\"}")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("Organization not found."));
    }

    @Test
    void anUnknownFlagCannotBeChanged() throws Exception {
        patchAs(mvc, bob, FLAGS + "/nope", "{\"name\": \"Renamed\"}")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("Flag not found."));
    }

    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            value = {
                "{}|NOTHING_TO_UPDATE",
                "{\"type\":\"STRING\"}|NOTHING_TO_UPDATE",
                "{\"name\":\"  \"}|INVALID_NAME"
            })
    void aBadChangeIsRefusedWithItsCode(String body, String code) throws Exception {
        patchAs(mvc, bob, FLAG, body)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(code));
    }

    @Test
    void aTooLongNameIsRefused() throws Exception {
        patchAs(mvc, bob, FLAG, "{\"name\": \"" + "n".repeat(201) + "\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    void aRefusedChangeDoesNotBumpTheVersion() throws Exception {
        patchAs(mvc, bob, FLAG, "{}").andExpect(status().isBadRequest());

        getAs(mvc, cara, FLAG).andExpect(jsonPath("$.version").value(1));
    }

    @Test
    void aChangeOnlyTouchesItsOwnFlag() throws Exception {
        postAs(mvc, ada, FLAGS, "{\"key\": \"other\", \"name\": \"Other\", \"type\": \"BOOLEAN\"}")
                .andExpect(status().isCreated());

        patchAs(mvc, bob, FLAG, "{\"name\": \"Renamed\"}").andExpect(status().isOk());

        getAs(mvc, cara, FLAGS + "/other")
                .andExpect(jsonPath("$.name").value("Other"))
                .andExpect(jsonPath("$.version").value(1));
    }

    // ---- archiving ----

    @Test
    void anEditorArchivesAFlag() throws Exception {
        postAs(mvc, bob, FLAG + "/archive", "")
                .andExpect(status().isOk())
                .andExpect(header().string("ETag", "\"2\""))
                .andExpect(jsonPath("$.key").value("new-checkout"))
                .andExpect(jsonPath("$.archivedAt").isNotEmpty())
                .andExpect(jsonPath("$.version").value(2));

        getAs(mvc, cara, FLAGS).andExpect(jsonPath("$.totalItems").value(0));
        getAs(mvc, cara, FLAGS + "?includeArchived=true").andExpect(jsonPath("$.totalItems").value(1));
    }

    @Test
    void archivingTwiceIsAConflict() throws Exception {
        postAs(mvc, bob, FLAG + "/archive", "").andExpect(status().isOk());

        postAs(mvc, bob, FLAG + "/archive", "")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("FLAG_ARCHIVED"));

        getAs(mvc, cara, FLAG).andExpect(jsonPath("$.version").value(2));
    }

    @Test
    void anArchivedFlagCannotBeChanged() throws Exception {
        postAs(mvc, bob, FLAG + "/archive", "").andExpect(status().isOk());

        patchAs(mvc, bob, FLAG, "{\"name\": \"Renamed\"}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("FLAG_ARCHIVED"));

        assertThat(storedName()).isEqualTo("New checkout");
    }

    @Test
    void aViewerCannotArchiveAFlag() throws Exception {
        postAs(mvc, cara, FLAG + "/archive", "")
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));

        String stillActive = "SELECT archived_at IS NULL FROM flags WHERE key = 'new-checkout'";
        assertThat(jdbc.sql(stillActive).query(Boolean.class).single()).isTrue();
    }

    @Test
    void anUnknownFlagCannotBeArchived() throws Exception {
        postAs(mvc, bob, FLAGS + "/nope/archive", "")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("Flag not found."));
    }

    @Test
    void archivingKeepsTheVariationsAndConfigs() throws Exception {
        postAs(mvc, bob, FLAG + "/archive", "").andExpect(status().isOk());

        assertThat(count("variations")).isEqualTo(2L);
        assertThat(count("flag_configs")).isEqualTo(3L);
    }

    // ---- other tenants ----

    @Test
    void aFlagOfAnotherOrganizationCannotBeChangedOrArchived() throws Exception {
        postAs(mvc, dan, "/v1/orgs", "{\"slug\": \"dans-co\", \"name\": \"Dans Co\"}")
                .andExpect(status().isCreated());
        postAs(mvc, dan, "/v1/orgs/dans-co/projects", "{\"key\": \"web-store\", \"name\": \"Web Store\"}")
                .andExpect(status().isCreated());
        String danFlag = "/v1/orgs/dans-co/projects/web-store/flags/new-checkout";

        patchAs(mvc, dan, danFlag, "{\"name\": \"Hacked\"}")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("Flag not found."));
        postAs(mvc, dan, danFlag + "/archive", "")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("Flag not found."));

        assertThat(storedName()).isEqualTo("New checkout");
        String stillActive = "SELECT archived_at IS NULL FROM flags WHERE key = 'new-checkout'";
        assertThat(jdbc.sql(stillActive).query(Boolean.class).single()).isTrue();
    }
}