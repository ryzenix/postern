package io.github.ryzenix.postern.audit.web;

import static io.github.ryzenix.postern.support.TestApi.getAs;
import static io.github.ryzenix.postern.support.TestApi.postAs;
import static io.github.ryzenix.postern.support.TestApi.signUpAndLogIn;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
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
class AuditLogIntegrationTest {

    private static final String LOG = "/v1/orgs/acme/audit-logs";
    private static final String FLAGS = "/v1/orgs/acme/projects/web-store/flags";
    private static final String MOBILE_FLAGS = "/v1/orgs/acme/projects/mobile/flags";

    private static final String NEW_CHECKOUT = """
            {"key": "new-checkout", "name": "New checkout",
             "description": "Shows the new checkout", "type": "BOOLEAN"}""";
    private static final String DARK_MODE = """
            {"key": "dark-mode", "name": "Dark mode",
             "description": "Dark theme", "type": "BOOLEAN"}""";
    private static final String TOGGLE_ON = "{\"enabled\": true}";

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
        postAs(mvc, ada, "/v1/orgs/acme/projects", "{\"key\": \"mobile\", \"name\": \"Mobile\"}")
                .andExpect(status().isCreated());
    }

    @AfterEach
    void cleanUp() {
        jdbc.sql("DELETE FROM organizations").update();
        jdbc.sql("DELETE FROM users").update();
    }

    /** Three changes in two projects: a flag created in each, then a toggle of the first. */
    private void makeThreeChanges() throws Exception {
        postAs(mvc, ada, FLAGS, NEW_CHECKOUT).andExpect(status().isCreated());
        postAs(mvc, ada, MOBILE_FLAGS, DARK_MODE).andExpect(status().isCreated());
        postAs(mvc, bob, FLAGS + "/new-checkout/environments/dev/toggle", TOGGLE_ON)
                .andExpect(status().isOk());
    }

    @Test
    void anOwnerSeesEveryChangeOfTheOrganizationNewestFirst() throws Exception {
        makeThreeChanges();

        getAs(mvc, ada, LOG)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(3))
                .andExpect(jsonPath("$.items[0].action").value("TOGGLED"))
                .andExpect(jsonPath("$.items[0].projectKey").value("web-store"))
                .andExpect(jsonPath("$.items[0].environmentKey").value("dev"))
                .andExpect(jsonPath("$.items[1].projectKey").value("mobile"))
                .andExpect(jsonPath("$.items[1].flagKey").value("dark-mode"))
                .andExpect(jsonPath("$.items[2].action").value("CREATED"))
                .andExpect(jsonPath("$.items[2].flagKey").value("new-checkout"))
                .andExpect(jsonPath("$.nextCursor").value(nullValue()));
    }

    @Test
    void theProjectKeyNarrowsTheLog() throws Exception {
        makeThreeChanges();

        getAs(mvc, ada, LOG + "?projectKey=mobile")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].flagKey").value("dark-mode"));
        getAs(mvc, ada, LOG + "?projectKey=no-such-project")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(0));
    }

    @Test
    void theEntityTypeNarrowsTheLog() throws Exception {
        makeThreeChanges();

        getAs(mvc, ada, LOG + "?entityType=FLAG_CONFIG")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].action").value("TOGGLED"));
        getAs(mvc, ada, LOG + "?entityType=FLAG")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(2));
    }

    @Test
    void theLogPagesWithACursor() throws Exception {
        makeThreeChanges();

        String firstPage = getAs(mvc, ada, LOG + "?limit=2")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[0].action").value("TOGGLED"))
                .andReturn()
                .getResponse()
                .getContentAsString();
        String next = JsonPath.read(firstPage, "$.nextCursor");
        assertThat(next).isNotBlank();

        getAs(mvc, ada, LOG + "?limit=2&cursor=" + next)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].flagKey").value("new-checkout"))
                .andExpect(jsonPath("$.nextCursor").value(nullValue()));
    }

    @Test
    void anotherOrganizationsChangesAreNotInTheLog() throws Exception {
        postAs(mvc, ada, FLAGS, NEW_CHECKOUT).andExpect(status().isCreated());
        postAs(mvc, dan, "/v1/orgs", "{\"slug\": \"globex\", \"name\": \"Globex\"}")
                .andExpect(status().isCreated());
        postAs(mvc, dan, "/v1/orgs/globex/projects", "{\"key\": \"web-store\", \"name\": \"Web Store\"}")
                .andExpect(status().isCreated());
        postAs(mvc, dan, "/v1/orgs/globex/projects/web-store/flags", DARK_MODE)
                .andExpect(status().isCreated());

        getAs(mvc, ada, LOG)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].flagKey").value("new-checkout"));
        getAs(mvc, dan, "/v1/orgs/globex/audit-logs")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].flagKey").value("dark-mode"));
        getAs(mvc, ada, "/v1/orgs/globex/audit-logs")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("Organization not found."));
    }

    @Test
    void onlyAnOwnerMayReadTheLog() throws Exception {
        makeThreeChanges();

        getAs(mvc, bob, LOG).andExpect(status().isForbidden());
        getAs(mvc, cara, LOG).andExpect(status().isForbidden());
        getAs(mvc, dan, LOG)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("Organization not found."));
    }

    @Test
    void aBadParameterIsRefused() throws Exception {
        getAs(mvc, ada, LOG + "?cursor=!!!")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_CURSOR"));
        getAs(mvc, ada, LOG + "?limit=0")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_LIMIT"));
        getAs(mvc, ada, LOG + "?entityType=USER")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_ENTITY_TYPE"));
    }
}