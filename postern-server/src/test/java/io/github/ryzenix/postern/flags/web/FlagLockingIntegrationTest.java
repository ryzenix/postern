package io.github.ryzenix.postern.flags.web;

import static io.github.ryzenix.postern.support.TestApi.archiveAs;
import static io.github.ryzenix.postern.support.TestApi.etagOf;
import static io.github.ryzenix.postern.support.TestApi.patchAs;
import static io.github.ryzenix.postern.support.TestApi.postAs;
import static io.github.ryzenix.postern.support.TestApi.putAs;
import static io.github.ryzenix.postern.support.TestApi.signUpAndLogIn;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.ryzenix.postern.TestcontainersConfiguration;
import io.github.ryzenix.postern.flags.domain.FlagConfigRepository;
import io.github.ryzenix.postern.flags.domain.FlagRepository;
import io.github.ryzenix.postern.flags.domain.NewConfig;
import io.github.ryzenix.postern.shared.web.RequestIdFilter;
import io.github.ryzenix.postern.support.TestApi;
import java.util.UUID;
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
class FlagLockingIntegrationTest {

    private static final String FLAGS = "/v1/orgs/acme/projects/web-store/flags";
    private static final String FLAG = FLAGS + "/new-checkout";
    private static final String DEV = FLAG + "/environments/dev";

    private static final String NEW_CHECKOUT = """
            {"key": "new-checkout", "name": "New checkout",
             "description": "Shows the new checkout", "type": "BOOLEAN"}""";
    private static final String RENAME = "{\"name\": \"Renamed\"}";
    private static final String CONFIG_ON =
            "{\"enabled\": true, \"offVariation\": \"off\", \"rules\": [], \"fallthrough\": {\"variation\": \"on\"}}";
    private static final String CONFIG_OFF =
            "{\"enabled\": false, \"offVariation\": \"off\", \"rules\": [], \"fallthrough\": {\"variation\": \"on\"}}";
    private static final String TOGGLE_ON = "{\"enabled\": true}";
    private static final String TOGGLE_OFF = "{\"enabled\": false}";

    private static final String V1 = "\"1\"";
    private static final String V2 = "\"2\"";

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private RequestIdFilter requestIdFilter;

    @Autowired
    private JdbcClient jdbc;

    @Autowired
    private FlagRepository flags;

    @Autowired
    private FlagConfigRepository configs;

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

    private String flagName() {
        return jdbc.sql("SELECT name FROM flags WHERE key = 'new-checkout'").query(String.class).single();
    }

    private String flagDescription() {
        return jdbc.sql("SELECT description FROM flags WHERE key = 'new-checkout'").query(String.class).single();
    }

    private long flagVersion() {
        return jdbc.sql("SELECT version FROM flags WHERE key = 'new-checkout'").query(Long.class).single();
    }

    private boolean flagIsArchived() {
        return jdbc.sql("SELECT archived_at IS NOT NULL FROM flags WHERE key = 'new-checkout'")
                .query(Boolean.class)
                .single();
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

    // ---- changing a flag ----

    @Test
    void aChangeWithoutIfMatchIsRefused() throws Exception {
        patchAs(mvc, bob, FLAG, RENAME, null)
                .andExpect(status().is(428))
                .andExpect(jsonPath("$.code").value("IF_MATCH_REQUIRED"));

        assertThat(flagName()).isEqualTo("New checkout");
    }

    @Test
    void aChangeWithAMalformedIfMatchIsRefused() throws Exception {
        patchAs(mvc, bob, FLAG, RENAME, "1")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_IF_MATCH"));

        assertThat(flagName()).isEqualTo("New checkout");
    }

    @Test
    void aChangeWithTheCurrentVersionIsAccepted() throws Exception {
        patchAs(mvc, bob, FLAG, RENAME, V1)
                .andExpect(status().isOk())
                .andExpect(header().string("ETag", V2))
                .andExpect(jsonPath("$.name").value("Renamed"));
    }

    @Test
    void aChangeWithAStaleVersionIsRefused() throws Exception {
        patchAs(mvc, bob, FLAG, "{\"name\": \"First\"}", V1).andExpect(status().isOk());

        patchAs(mvc, bob, FLAG, "{\"name\": \"Second\"}", V1)
                .andExpect(status().is(412))
                .andExpect(jsonPath("$.code").value("STALE_VERSION"));

        assertThat(flagName()).isEqualTo("First");
        assertThat(flagVersion()).isEqualTo(2L);
    }

    @Test
    void twoEditorsReadingTheSameVersionCannotBothSave() throws Exception {
        String adasCopy = etagOf(mvc, ada, FLAG);
        String bobsCopy = etagOf(mvc, bob, FLAG);

        patchAs(mvc, bob, FLAG, "{\"name\": \"Bobs name\"}", bobsCopy).andExpect(status().isOk());
        patchAs(mvc, ada, FLAG, "{\"description\": \"Adas text\"}", adasCopy)
                .andExpect(status().is(412))
                .andExpect(jsonPath("$.code").value("STALE_VERSION"));

        assertThat(flagName()).isEqualTo("Bobs name");
        assertThat(flagDescription()).isEqualTo("Shows the new checkout");
        // after reading the new version, Ada's change goes through
        patchAs(mvc, ada, FLAG, "{\"description\": \"Adas text\"}").andExpect(status().isOk());
        assertThat(flagDescription()).isEqualTo("Adas text");
    }

    @Test
    void anArchiveWithoutIfMatchIsRefused() throws Exception {
        archiveAs(mvc, bob, FLAG, null)
                .andExpect(status().is(428))
                .andExpect(jsonPath("$.code").value("IF_MATCH_REQUIRED"));

        assertThat(flagIsArchived()).isFalse();
    }

    @Test
    void anArchiveWithAStaleVersionIsRefused() throws Exception {
        patchAs(mvc, bob, FLAG, RENAME, V1).andExpect(status().isOk());

        archiveAs(mvc, bob, FLAG, V1)
                .andExpect(status().is(412))
                .andExpect(jsonPath("$.code").value("STALE_VERSION"));

        assertThat(flagIsArchived()).isFalse();
    }

    // ---- replacing a config ----

    @Test
    void aReplaceWithoutIfMatchIsRefused() throws Exception {
        putAs(mvc, bob, DEV, CONFIG_ON, null)
                .andExpect(status().is(428))
                .andExpect(jsonPath("$.code").value("IF_MATCH_REQUIRED"));

        assertThat(configVersion()).isEqualTo(1L);
    }

    @Test
    void aReplaceWithTheCurrentVersionIsAccepted() throws Exception {
        putAs(mvc, bob, DEV, CONFIG_ON, V1)
                .andExpect(status().isOk())
                .andExpect(header().string("ETag", V2))
                .andExpect(jsonPath("$.enabled").value(true));
    }

    @Test
    void aReplaceWithAStaleVersionIsRefused() throws Exception {
        postAs(mvc, bob, DEV + "/toggle", TOGGLE_ON).andExpect(status().isOk());

        putAs(mvc, bob, DEV, CONFIG_OFF, V1)
                .andExpect(status().is(412))
                .andExpect(jsonPath("$.code").value("STALE_VERSION"));

        assertThat(configEnabled()).isTrue();
        assertThat(configVersion()).isEqualTo(2L);
    }

    @Test
    void aToggleAndAReplaceShareOneVersion() throws Exception {
        putAs(mvc, bob, DEV, CONFIG_ON, V1).andExpect(status().isOk());

        postAs(mvc, bob, DEV + "/toggle", TOGGLE_OFF, V1).andExpect(status().is(412));
        postAs(mvc, bob, DEV + "/toggle", TOGGLE_OFF, V2)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(3));
    }

    // ---- toggling ----

    @Test
    void aToggleWithoutIfMatchStillWorks() throws Exception {
        postAs(mvc, bob, DEV + "/toggle", TOGGLE_ON)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(true));
    }

    @Test
    void aToggleWithAStaleVersionIsRefused() throws Exception {
        postAs(mvc, bob, DEV + "/toggle", TOGGLE_ON).andExpect(status().isOk());

        postAs(mvc, bob, DEV + "/toggle", TOGGLE_OFF, V1)
                .andExpect(status().is(412))
                .andExpect(jsonPath("$.code").value("STALE_VERSION"));

        assertThat(configEnabled()).isTrue();
    }

    @Test
    void aToggleWithAMalformedIfMatchIsRefused() throws Exception {
        postAs(mvc, bob, DEV + "/toggle", TOGGLE_ON, "1")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_IF_MATCH"));

        assertThat(configEnabled()).isFalse();
    }

    // ---- who hears what first ----

    @Test
    void aViewerIsRefusedBeforeTheVersionIsLookedAt() throws Exception {
        patchAs(mvc, cara, FLAG, RENAME, null)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void anOutsiderIsToldNothingAboutVersions() throws Exception {
        patchAs(mvc, dan, FLAG, RENAME, null)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("Organization not found."));
    }

    @Test
    void anUnknownFlagIsNotFoundBeforeTheVersionIsLookedAt() throws Exception {
        patchAs(mvc, bob, FLAGS + "/nope", RENAME, null)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("Flag not found."));
    }

    // ---- the version guard in the SQL itself, which holds even if two requests race past the check ----

    @Test
    void theFlagUpdateOnlyAppliesToTheVersionItIsGiven() {
        UUID id = flagId();

        assertThat(flags.updateDetails(id, 9L, "Wrong", null)).isFalse();
        assertThat(flagName()).isEqualTo("New checkout");

        assertThat(flags.updateDetails(id, 1L, "Right", null)).isTrue();
        assertThat(flagName()).isEqualTo("Right");
        assertThat(flagVersion()).isEqualTo(2L);
    }

    @Test
    void theArchiveOnlyAppliesToTheVersionItIsGiven() {
        UUID id = flagId();

        assertThat(flags.archive(id, 9L)).isFalse();
        assertThat(flagIsArchived()).isFalse();

        assertThat(flags.archive(id, 1L)).isTrue();
        assertThat(flagIsArchived()).isTrue();
    }

    @Test
    void theConfigReplaceOnlyAppliesToTheVersionItIsGiven() {
        NewConfig config = new NewConfig(true, "off", "[]", "{\"variation\": \"on\"}");

        assertThat(configs.replace(flagId(), devId(), 9L, config)).isFalse();
        assertThat(configEnabled()).isFalse();

        assertThat(configs.replace(flagId(), devId(), 1L, config)).isTrue();
        assertThat(configEnabled()).isTrue();
        assertThat(configVersion()).isEqualTo(2L);
    }

    @Test
    void theToggleChecksTheVersionOnlyWhenItIsGiven() {
        assertThat(configs.setEnabled(flagId(), devId(), true, 9L)).isFalse();
        assertThat(configEnabled()).isFalse();

        assertThat(configs.setEnabled(flagId(), devId(), true, null)).isTrue();
        assertThat(configEnabled()).isTrue();

        assertThat(configs.setEnabled(flagId(), devId(), false, 2L)).isTrue();
        assertThat(configEnabled()).isFalse();
    }
}