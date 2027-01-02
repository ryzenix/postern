package io.github.ryzenix.postern.tenancy.web;

import static io.github.ryzenix.postern.support.TestApi.deleteAs;
import static io.github.ryzenix.postern.support.TestApi.getAs;
import static io.github.ryzenix.postern.support.TestApi.postAs;
import static io.github.ryzenix.postern.support.TestApi.signUpAndLogIn;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.ryzenix.postern.TestcontainersConfiguration;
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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.context.WebApplicationContext;

@Tag("integration")
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class EnvironmentAuditIntegrationTest {

    private static final String ENVS = "/v1/orgs/acme/projects/web-store/environments";
    private static final String LOG = "/v1/orgs/acme/audit-logs?entityType=ENVIRONMENT";
    private static final String QA = "{\"key\": \"qa\", \"name\": \"QA\"}";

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

    private long environmentRows() {
        return jdbc.sql("SELECT count(*) FROM audit_logs WHERE entity_type = 'ENVIRONMENT'")
                .query(Long.class)
                .single();
    }

    @Test
    void addingAnEnvironmentWritesOneRow() throws Exception {
        postAs(mvc, ada, ENVS, QA).andExpect(status().isCreated());

        getAs(mvc, ada, LOG)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].action").value("CREATED"))
                .andExpect(jsonPath("$.items[0].entityType").value("ENVIRONMENT"))
                .andExpect(jsonPath("$.items[0].projectKey").value("web-store"))
                .andExpect(jsonPath("$.items[0].environmentKey").value("qa"))
                .andExpect(jsonPath("$.items[0].flagKey").value(nullValue()))
                .andExpect(jsonPath("$.items[0].actorName").value("Test User"))
                .andExpect(jsonPath("$.items[0].before").value(nullValue()))
                .andExpect(jsonPath("$.items[0].after.key").value("qa"))
                .andExpect(jsonPath("$.items[0].after.name").value("QA"))
                .andExpect(jsonPath("$.items[0].after.configVersion").value(0));
    }

    @Test
    void removingAnEnvironmentWritesARowThatOutlivesIt() throws Exception {
        postAs(mvc, ada, ENVS, QA).andExpect(status().isCreated());
        deleteAs(mvc, ada, ENVS + "/qa").andExpect(status().isNoContent());

        getAs(mvc, ada, LOG)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[0].action").value("DELETED"))
                .andExpect(jsonPath("$.items[0].environmentKey").value("qa"))
                .andExpect(jsonPath("$.items[0].before.key").value("qa"))
                .andExpect(jsonPath("$.items[0].before.name").value("QA"))
                .andExpect(jsonPath("$.items[0].after").value(nullValue()))
                .andExpect(jsonPath("$.items[1].action").value("CREATED"));
    }

    @Test
    void refusedRequestsWriteNothing() throws Exception {
        postAs(mvc, bob, ENVS, QA).andExpect(status().isForbidden());
        postAs(mvc, ada, ENVS, QA).andExpect(status().isCreated());
        postAs(mvc, ada, ENVS, QA).andExpect(status().isConflict());
        deleteAs(mvc, ada, ENVS + "/ghost").andExpect(status().isNotFound());

        assertThat(environmentRows()).isEqualTo(1L);
    }
}