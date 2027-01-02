package io.github.ryzenix.postern.tenancy.web;

import static io.github.ryzenix.postern.support.TestApi.deleteAs;
import static io.github.ryzenix.postern.support.TestApi.postAs;
import static io.github.ryzenix.postern.support.TestApi.signUpAndLogIn;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.doThrow;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.ryzenix.postern.TestcontainersConfiguration;
import io.github.ryzenix.postern.audit.domain.AuditEntityType;
import io.github.ryzenix.postern.audit.service.AuditService;
import io.github.ryzenix.postern.shared.web.RequestIdFilter;
import io.github.ryzenix.postern.support.TestApi;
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

/** If the audit row of an environment change cannot be written, the change must not happen. */
@Tag("integration")
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class EnvironmentAuditRollbackIntegrationTest {

    private static final String PROJECT = "/v1/orgs/acme/projects/web-store";
    private static final String ENVS = PROJECT + "/environments";
    private static final String QA = "{\"key\": \"qa\", \"name\": \"QA\"}";
    private static final String NEW_CHECKOUT =
            "{\"key\": \"new-checkout\", \"name\": \"Flag\", \"description\": \"A flag\", \"type\": \"BOOLEAN\"}";

    // A mock writes nothing, so flags can be created as usual; only environment rows are made to fail.
    @MockitoBean
    private AuditService audit;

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
        postAs(mvc, ada, PROJECT + "/flags", NEW_CHECKOUT).andExpect(status().isCreated());
    }

    @AfterEach
    void cleanUp() {
        jdbc.sql("DELETE FROM organizations").update();
        jdbc.sql("DELETE FROM users").update();
    }

    private void environmentRowsFail() {
        doThrow(new IllegalStateException("boom"))
                .when(audit)
                .record(argThat(event -> event.entityType() == AuditEntityType.ENVIRONMENT));
    }

    private long count(String table) {
        return jdbc.sql("SELECT count(*) FROM " + table).query(Long.class).single();
    }

    @Test
    void anEnvironmentThatCannotBeRecordedIsNotAdded() throws Exception {
        environmentRowsFail();

        postAs(mvc, ada, ENVS, QA).andExpect(status().isInternalServerError());

        assertThat(count("environments")).isEqualTo(3L);
        assertThat(count("flag_configs")).isEqualTo(3L); // one flag in three environments, no strays
    }

    @Test
    void anEnvironmentThatCannotBeRecordedIsNotRemoved() throws Exception {
        postAs(mvc, ada, ENVS, QA).andExpect(status().isCreated());
        environmentRowsFail();

        deleteAs(mvc, ada, ENVS + "/qa").andExpect(status().isInternalServerError());

        assertThat(count("environments")).isEqualTo(4L);
        assertThat(count("flag_configs")).isEqualTo(4L); // its config was deleted and is back again
    }
}