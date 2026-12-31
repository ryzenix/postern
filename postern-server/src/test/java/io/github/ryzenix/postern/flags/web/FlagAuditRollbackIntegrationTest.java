package io.github.ryzenix.postern.flags.web;

import static io.github.ryzenix.postern.support.TestApi.postAs;
import static io.github.ryzenix.postern.support.TestApi.putAs;
import static io.github.ryzenix.postern.support.TestApi.signUpAndLogIn;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.ryzenix.postern.TestcontainersConfiguration;
import io.github.ryzenix.postern.shared.web.RequestIdFilter;
import io.github.ryzenix.postern.support.TestApi;
import io.github.ryzenix.postern.tenancy.service.EnvironmentVersionService;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.context.WebApplicationContext;

@Tag("integration")
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class FlagAuditRollbackIntegrationTest {

    private static final String FLAGS = "/v1/orgs/acme/projects/web-store/flags";
    private static final String DEV = FLAGS + "/new-checkout/environments/dev";

    private static final String NEW_CHECKOUT = """
            {"key": "new-checkout", "name": "New checkout",
             "description": "Shows the new checkout", "type": "BOOLEAN"}""";
    private static final String CONFIG_ON =
            "{\"enabled\": true, \"offVariation\": \"off\", \"rules\": [], \"fallthrough\": {\"variation\": \"on\"}}";

    @MockitoBean
    private EnvironmentVersionService environmentVersions;

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private RequestIdFilter requestIdFilter;

    @Autowired
    private JdbcClient jdbc;

    private MockMvc mvc;
    private String ada;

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

    private long count(String table) {
        return jdbc.sql("SELECT count(*) FROM " + table).query(Long.class).single();
    }

    @Test
    void aFlagThatCannotBeFinishedLeavesNothingBehind() throws Exception {
        doThrow(new IllegalStateException("boom")).when(environmentVersions).bumpAll(any(UUID.class));

        postAs(mvc, ada, FLAGS, NEW_CHECKOUT).andExpect(status().isInternalServerError());

        assertThat(count("flags")).isZero();
        assertThat(count("flag_configs")).isZero();
        assertThat(count("audit_logs")).isZero();
    }

    @Test
    void aConfigChangeThatCannotBeFinishedLeavesNoAuditRow() throws Exception {
        postAs(mvc, ada, FLAGS, NEW_CHECKOUT).andExpect(status().isCreated());
        long auditRows = count("audit_logs");
        doThrow(new IllegalStateException("boom")).when(environmentVersions).bump(any(UUID.class));

        putAs(mvc, ada, DEV, CONFIG_ON).andExpect(status().isInternalServerError());

        assertThat(count("audit_logs")).isEqualTo(auditRows);
        assertThat(jdbc.sql("SELECT c.enabled FROM flag_configs c JOIN environments e ON e.id = c.environment_id"
                                + " WHERE e.key = 'dev'")
                        .query(Boolean.class)
                        .single())
                .isFalse();
        assertThat(jdbc.sql("SELECT c.version FROM flag_configs c JOIN environments e ON e.id = c.environment_id"
                                + " WHERE e.key = 'dev'")
                        .query(Long.class)
                        .single())
                .isEqualTo(1L);
    }
}