package io.github.ryzenix.postern.tenancy.web;

import static io.github.ryzenix.postern.support.TestApi.getAs;
import static io.github.ryzenix.postern.support.TestApi.postAs;
import static io.github.ryzenix.postern.support.TestApi.signUpAndLogIn;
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
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.context.WebApplicationContext;

@Tag("integration")
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class ProjectIntegrationTest {

    private static final String PROJECTS = "/v1/orgs/acme/projects";
    private static final String WEB_STORE = "{\"key\": \"web-store\", \"name\": \"Web Store\"}";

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
    }

    @AfterEach
    void cleanUp() {
        jdbc.sql("DELETE FROM organizations").update();
        jdbc.sql("DELETE FROM users").update();
    }

    @Test
    void anEditorCreatesAProjectWithDevStagingAndProd() throws Exception {
        postAs(mvc, bob, PROJECTS, WEB_STORE)
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", PROJECTS + "/web-store"))
                .andExpect(jsonPath("$.key").value("web-store"))
                .andExpect(jsonPath("$.name").value("Web Store"));

        getAs(mvc, cara, PROJECTS + "/web-store/environments")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[0].key").value("dev"))
                .andExpect(jsonPath("$[0].name").value("Development"))
                .andExpect(jsonPath("$[0].configVersion").value(0))
                .andExpect(jsonPath("$[1].key").value("staging"))
                .andExpect(jsonPath("$[2].key").value("prod"));
    }

    @Test
    void aViewerCannotCreateAProject() throws Exception {
        postAs(mvc, cara, PROJECTS, WEB_STORE)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void anOutsiderGets404EverywhereNotForbidden() throws Exception {
        postAs(mvc, ada, PROJECTS, WEB_STORE).andExpect(status().isCreated());

        postAs(mvc, dan, PROJECTS, "{\"key\": \"other\", \"name\": \"Other\"}")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        getAs(mvc, dan, PROJECTS).andExpect(status().isNotFound());
        getAs(mvc, dan, PROJECTS + "/web-store").andExpect(status().isNotFound());
        getAs(mvc, dan, PROJECTS + "/web-store/environments").andExpect(status().isNotFound());
    }

    @Test
    void aTakenKeyIsRejectedWithKeyTaken() throws Exception {
        postAs(mvc, ada, PROJECTS, WEB_STORE).andExpect(status().isCreated());

        postAs(mvc, bob, PROJECTS, WEB_STORE)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("KEY_TAKEN"));
    }

    @Test
    void theSameKeyIsFineInAnotherOrganization() throws Exception {
        postAs(mvc, ada, PROJECTS, WEB_STORE).andExpect(status().isCreated());
        postAs(mvc, dan, "/v1/orgs", "{\"slug\": \"globex\", \"name\": \"Globex\"}")
                .andExpect(status().isCreated());

        postAs(mvc, dan, "/v1/orgs/globex/projects", WEB_STORE).andExpect(status().isCreated());
    }

    @ParameterizedTest
    @ValueSource(strings = {"Web", "-web", "w", "has space"})
    void anInvalidKeyIsRejected(String key) throws Exception {
        postAs(mvc, ada, PROJECTS, "{\"key\": \"%s\", \"name\": \"Web\"}".formatted(key))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors[0].field").value("key"));
    }

    @Test
    void aBlankNameIsRejected() throws Exception {
        postAs(mvc, ada, PROJECTS, "{\"key\": \"web-store\", \"name\": \" \"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("name"));
    }

    @Test
    void theListIsPagedAndOrderedByKey() throws Exception {
        for (String key : new String[] {"c-proj", "a-proj", "b-proj"}) {
            postAs(mvc, ada, PROJECTS, "{\"key\": \"%s\", \"name\": \"Project\"}".formatted(key))
                    .andExpect(status().isCreated());
        }

        getAs(mvc, cara, PROJECTS + "?page=0&size=2")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[0].key").value("a-proj"))
                .andExpect(jsonPath("$.items[1].key").value("b-proj"))
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(2))
                .andExpect(jsonPath("$.totalItems").value(3));
        getAs(mvc, cara, PROJECTS + "?page=1&size=2")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].key").value("c-proj"));
    }

    @ParameterizedTest
    @CsvSource({"-1,20", "0,0", "0,101"})
    void badPagingValuesAreRejected(int page, int size) throws Exception {
        getAs(mvc, ada, PROJECTS + "?page=%d&size=%d".formatted(page, size))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_PAGE"));
    }

    @Test
    void aMemberCanReadAProjectAndAnUnknownKeyIs404() throws Exception {
        postAs(mvc, ada, PROJECTS, WEB_STORE).andExpect(status().isCreated());

        getAs(mvc, cara, PROJECTS + "/web-store")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.key").value("web-store"))
                .andExpect(jsonPath("$.name").value("Web Store"));
        getAs(mvc, cara, PROJECTS + "/ghost")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("Project not found."));
    }

    @Test
    void aProjectOfAnotherOrganizationIsInvisible() throws Exception {
        postAs(mvc, dan, "/v1/orgs", "{\"slug\": \"globex\", \"name\": \"Globex\"}")
                .andExpect(status().isCreated());
        postAs(mvc, dan, "/v1/orgs/globex/projects", "{\"key\": \"secret\", \"name\": \"Secret\"}")
                .andExpect(status().isCreated());

        getAs(mvc, ada, PROJECTS + "/secret")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("Project not found."));
        getAs(mvc, ada, "/v1/orgs/globex/projects/secret")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("Organization not found."));
    }
}