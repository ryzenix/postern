package io.github.ryzenix.postern.flags.web;

import static io.github.ryzenix.postern.support.TestApi.archiveAs;
import static io.github.ryzenix.postern.support.TestApi.patchAs;
import static io.github.ryzenix.postern.support.TestApi.postAs;
import static io.github.ryzenix.postern.support.TestApi.putAs;
import static io.github.ryzenix.postern.support.TestApi.signUpAndLogIn;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.ryzenix.postern.TestcontainersConfiguration;
import io.github.ryzenix.postern.shared.web.RequestIdFilter;
import io.github.ryzenix.postern.support.TestApi;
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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@Tag("integration")
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class FlagAuditIntegrationTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private static final String FLAGS = "/v1/orgs/acme/projects/web-store/flags";
    private static final String FLAG = FLAGS + "/new-checkout";
    private static final String DEV = FLAG + "/environments/dev";
    private static final String PROD = FLAG + "/environments/prod";

    private static final String NEW_CHECKOUT = """
            {"key": "new-checkout", "name": "New checkout",
             "description": "Shows the new checkout", "type": "BOOLEAN"}""";
    private static final String RENAME = "{\"name\": \"Renamed\"}";
    private static final String CONFIG_ON =
            "{\"enabled\": true, \"offVariation\": \"off\", \"rules\": [], \"fallthrough\": {\"variation\": \"on\"}}";
    private static final String TOGGLE_ON = "{\"enabled\": true}";

    private record Row(
            UUID organization,
            UUID actor,
            String action,
            String entityType,
            UUID entity,
            String project,
            String flag,
            String environment,
            JsonNode before,
            JsonNode after) {}

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private RequestIdFilter requestIdFilter;

    @Autowired
    private JdbcClient jdbc;

    private MockMvc mvc;
    private String ada; // OWNER of acme
    private String bob; // EDITOR in acme

    @BeforeEach
    void setUp() throws Exception {
        mvc = TestApi.mockMvc(context, requestIdFilter);
        ada = signUpAndLogIn(mvc, "ada@example.com");
        bob = signUpAndLogIn(mvc, "bob@example.com");
        postAs(mvc, ada, "/v1/orgs", "{\"slug\": \"acme\", \"name\": \"Acme Inc\"}")
                .andExpect(status().isCreated());
        postAs(mvc, ada, "/v1/orgs/acme/members", "{\"email\": \"bob@example.com\", \"role\": \"EDITOR\"}")
                .andExpect(status().isCreated());
        postAs(mvc, ada, "/v1/orgs/acme/projects", "{\"key\": \"web-store\", \"name\": \"Web Store\"}")
                .andExpect(status().isCreated());
    }

    @AfterEach
    void cleanUp() {
        jdbc.sql("DELETE FROM organizations").update();
        jdbc.sql("DELETE FROM users").update();
    }

    private void createFlag() throws Exception {
        postAs(mvc, ada, FLAGS, NEW_CHECKOUT).andExpect(status().isCreated());
    }

    private UUID uuid(String sql) {
        return jdbc.sql(sql).query((rs, n) -> rs.getObject(1, UUID.class)).single();
    }

    private UUID userId(String email) {
        return jdbc.sql("SELECT id FROM users WHERE email = :email")
                .param("email", email)
                .query((rs, n) -> rs.getObject(1, UUID.class))
                .single();
    }

    private static JsonNode json(String text) {
        return text == null ? null : JSON.readTree(text);
    }

    private List<Row> rows() {
        return jdbc.sql("SELECT organization_id, actor_id, action, entity_type, entity_id, project_key, flag_key,"
                        + " environment_key, CAST(before_state AS text) AS before_state,"
                        + " CAST(after_state AS text) AS after_state FROM audit_logs ORDER BY id")
                .query((rs, n) -> new Row(
                        rs.getObject("organization_id", UUID.class),
                        rs.getObject("actor_id", UUID.class),
                        rs.getString("action"),
                        rs.getString("entity_type"),
                        rs.getObject("entity_id", UUID.class),
                        rs.getString("project_key"),
                        rs.getString("flag_key"),
                        rs.getString("environment_key"),
                        json(rs.getString("before_state")),
                        json(rs.getString("after_state"))))
                .list();
    }

    private Row latest() {
        List<Row> all = rows();
        return all.get(all.size() - 1);
    }

    @Test
    void creatingAFlagWritesOneCreatedRow() throws Exception {
        postAs(mvc, bob, FLAGS, NEW_CHECKOUT).andExpect(status().isCreated());

        List<Row> rows = rows();
        assertThat(rows).hasSize(1);
        Row row = rows.get(0);
        assertThat(row.action()).isEqualTo("CREATED");
        assertThat(row.entityType()).isEqualTo("FLAG");
        assertThat(row.organization()).isEqualTo(uuid("SELECT id FROM organizations WHERE slug = 'acme'"));
        assertThat(row.actor()).isEqualTo(userId("bob@example.com"));
        assertThat(row.entity()).isEqualTo(uuid("SELECT id FROM flags WHERE key = 'new-checkout'"));
        assertThat(row.project()).isEqualTo("web-store");
        assertThat(row.flag()).isEqualTo("new-checkout");
        assertThat(row.environment()).isNull();
        assertThat(row.before()).isNull();
        assertThat(row.after().get("key").asString()).isEqualTo("new-checkout");
        assertThat(row.after().get("version").longValue()).isEqualTo(1L);
        assertThat(row.after().get("archived").booleanValue()).isFalse();
        assertThat(row.after().get("variations").isArray()).isTrue();
    }

    @Test
    void updatingAFlagRecordsWhatItWasAndWhatItBecame() throws Exception {
        createFlag();

        patchAs(mvc, bob, FLAG, RENAME).andExpect(status().isOk());

        Row row = latest();
        assertThat(row.action()).isEqualTo("UPDATED");
        assertThat(row.entityType()).isEqualTo("FLAG");
        assertThat(row.actor()).isEqualTo(userId("bob@example.com"));
        assertThat(row.before().get("name").asString()).isEqualTo("New checkout");
        assertThat(row.after().get("name").asString()).isEqualTo("Renamed");
        assertThat(row.before().get("version").longValue()).isEqualTo(1L);
        assertThat(row.after().get("version").longValue()).isEqualTo(2L);
    }

    @Test
    void archivingAFlagWritesAnArchivedRow() throws Exception {
        createFlag();

        archiveAs(mvc, bob, FLAG).andExpect(status().isOk());

        Row row = latest();
        assertThat(row.action()).isEqualTo("ARCHIVED");
        assertThat(row.entityType()).isEqualTo("FLAG");
        assertThat(row.before().get("archived").booleanValue()).isFalse();
        assertThat(row.after().get("archived").booleanValue()).isTrue();
        assertThat(row.after().get("version").longValue()).isEqualTo(2L);
    }

    @Test
    void replacingAConfigWritesAnUpdatedConfigRow() throws Exception {
        createFlag();

        putAs(mvc, bob, DEV, CONFIG_ON).andExpect(status().isOk());

        Row row = latest();
        assertThat(row.action()).isEqualTo("UPDATED");
        assertThat(row.entityType()).isEqualTo("FLAG_CONFIG");
        assertThat(row.entity())
                .isEqualTo(uuid("SELECT c.id FROM flag_configs c JOIN environments e ON e.id = c.environment_id"
                        + " WHERE e.key = 'dev'"));
        assertThat(row.project()).isEqualTo("web-store");
        assertThat(row.flag()).isEqualTo("new-checkout");
        assertThat(row.environment()).isEqualTo("dev");
        assertThat(row.before().get("enabled").booleanValue()).isFalse();
        assertThat(row.after().get("enabled").booleanValue()).isTrue();
        assertThat(row.before().get("version").longValue()).isEqualTo(1L);
        assertThat(row.after().get("version").longValue()).isEqualTo(2L);
        assertThat(row.after().get("rules").isArray()).isTrue();
        assertThat(row.after().get("fallthrough").get("variation").asString()).isEqualTo("on");
    }

    @Test
    void aToggleWritesATOGGLEDRow() throws Exception {
        createFlag();

        postAs(mvc, bob, PROD + "/toggle", TOGGLE_ON).andExpect(status().isOk());

        Row row = latest();
        assertThat(row.action()).isEqualTo("TOGGLED");
        assertThat(row.entityType()).isEqualTo("FLAG_CONFIG");
        assertThat(row.environment()).isEqualTo("prod");
        assertThat(row.before().get("enabled").booleanValue()).isFalse();
        assertThat(row.after().get("enabled").booleanValue()).isTrue();
    }

    @Test
    void aToggleThatChangesNothingWritesNoRow() throws Exception {
        createFlag();
        postAs(mvc, bob, DEV + "/toggle", TOGGLE_ON).andExpect(status().isOk());
        int before = rows().size();

        postAs(mvc, bob, DEV + "/toggle", TOGGLE_ON).andExpect(status().isOk());

        assertThat(rows()).hasSize(before);
    }

    @Test
    void refusedRequestsWriteNothing() throws Exception {
        createFlag();
        int before = rows().size();

        patchAs(mvc, bob, FLAG, RENAME, "\"9\"").andExpect(status().is(412));
        patchAs(mvc, bob, FLAG, RENAME, null).andExpect(status().is(428));
        postAs(mvc, ada, FLAGS, NEW_CHECKOUT).andExpect(status().isConflict());
        putAs(mvc, bob, DEV, "{\"enabled\": 1}").andExpect(status().isBadRequest());

        assertThat(rows()).hasSize(before);
    }
}