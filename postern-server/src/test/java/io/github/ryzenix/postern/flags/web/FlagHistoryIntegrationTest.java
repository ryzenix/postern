package io.github.ryzenix.postern.flags.web;

import static io.github.ryzenix.postern.support.TestApi.archiveAs;
import static io.github.ryzenix.postern.support.TestApi.getAs;
import static io.github.ryzenix.postern.support.TestApi.patchAs;
import static io.github.ryzenix.postern.support.TestApi.postAs;
import static io.github.ryzenix.postern.support.TestApi.putAs;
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
class FlagHistoryIntegrationTest {

    private static final String FLAGS = "/v1/orgs/acme/projects/web-store/flags";
    private static final String FLAG = FLAGS + "/new-checkout";
    private static final String HISTORY = FLAG + "/history";
    private static final String DEV = FLAG + "/environments/dev";
    private static final String PROD = FLAG + "/environments/prod";

    private static final String NEW_CHECKOUT = """
            {"key": "new-checkout", "name": "New checkout",
             "description": "Shows the new checkout", "type": "BOOLEAN"}""";
    private static final String DARK_MODE = """
            {"key": "dark-mode", "name": "Dark mode",
             "description": "Dark theme", "type": "BOOLEAN"}""";
    private static final String RENAME = "{\"name\": \"Renamed\"}";
    private static final String CONFIG_ON =
            "{\"enabled\": true, \"offVariation\": \"off\", \"rules\": [], \"fallthrough\": {\"variation\": \"on\"}}";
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
    }

    @AfterEach
    void cleanUp() {
        jdbc.sql("DELETE FROM organizations").update();
        jdbc.sql("DELETE FROM users").update();
    }

    private void createFlag() throws Exception {
        postAs(mvc, ada, FLAGS, NEW_CHECKOUT).andExpect(status().isCreated());
    }

    /** Four changes to the flag: created, config replaced (dev), toggled (prod), renamed. */
    private void makeFourChanges() throws Exception {
        createFlag();
        putAs(mvc, bob, DEV, CONFIG_ON).andExpect(status().isOk());
        postAs(mvc, bob, PROD + "/toggle", TOGGLE_ON).andExpect(status().isOk());
        patchAs(mvc, bob, FLAG, RENAME).andExpect(status().isOk());
    }

    @Test
    void theHistoryListsFlagAndConfigChangesNewestFirst() throws Exception {
        makeFourChanges();

        getAs(mvc, ada, HISTORY)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(4))
                .andExpect(jsonPath("$.items[0].action").value("UPDATED"))
                .andExpect(jsonPath("$.items[0].entityType").value("FLAG"))
                .andExpect(jsonPath("$.items[0].actorName").value("Test User"))
                .andExpect(jsonPath("$.items[0].before.name").value("New checkout"))
                .andExpect(jsonPath("$.items[0].after.name").value("Renamed"))
                .andExpect(jsonPath("$.items[1].action").value("TOGGLED"))
                .andExpect(jsonPath("$.items[1].environmentKey").value("prod"))
                .andExpect(jsonPath("$.items[2].action").value("UPDATED"))
                .andExpect(jsonPath("$.items[2].entityType").value("FLAG_CONFIG"))
                .andExpect(jsonPath("$.items[3].action").value("CREATED"))
                .andExpect(jsonPath("$.nextCursor").value(nullValue()));
    }

    @Test
    void thePagesFollowTheCursorToTheOldestChange() throws Exception {
        makeFourChanges();

        String firstPage = getAs(mvc, ada, HISTORY + "?limit=3")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(3))
                .andExpect(jsonPath("$.items[0].action").value("UPDATED"))
                .andExpect(jsonPath("$.items[1].action").value("TOGGLED"))
                .andExpect(jsonPath("$.items[2].entityType").value("FLAG_CONFIG"))
                .andReturn()
                .getResponse()
                .getContentAsString();
        String next = JsonPath.read(firstPage, "$.nextCursor");
        assertThat(next).isNotBlank();

        getAs(mvc, ada, HISTORY + "?limit=3&cursor=" + next)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].action").value("CREATED"))
                .andExpect(jsonPath("$.nextCursor").value(nullValue()));
    }

    @Test
    void anotherFlagsChangesAreNotInThisHistory() throws Exception {
        createFlag();
        postAs(mvc, ada, FLAGS, DARK_MODE).andExpect(status().isCreated());
        postAs(mvc, bob, FLAGS + "/dark-mode/environments/dev/toggle", TOGGLE_ON)
                .andExpect(status().isOk());

        getAs(mvc, ada, HISTORY)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].flagKey").value("new-checkout"));
    }

    @Test
    void anArchivedFlagKeepsItsHistory() throws Exception {
        createFlag();
        archiveAs(mvc, bob, FLAG).andExpect(status().isOk());

        getAs(mvc, ada, HISTORY)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[0].action").value("ARCHIVED"));
    }

    @Test
    void anUnknownFlagHasNoHistory() throws Exception {
        getAs(mvc, cara, FLAGS + "/nope/history")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("Flag not found."));
    }

    @Test
    void aViewerMayReadTheHistory() throws Exception {
        createFlag();

        getAs(mvc, cara, HISTORY).andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(1));
    }

    @Test
    void anOutsiderIsToldTheOrganizationDoesNotExist() throws Exception {
        createFlag();

        getAs(mvc, dan, HISTORY)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("Organization not found."));
    }

    @Test
    void aBadCursorOrLimitIsRefused() throws Exception {
        createFlag();

        getAs(mvc, cara, HISTORY + "?cursor=!!!")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_CURSOR"));
        getAs(mvc, cara, HISTORY + "?limit=0")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_LIMIT"));
        getAs(mvc, cara, HISTORY + "?limit=101")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_LIMIT"));
    }
}