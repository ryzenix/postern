package io.github.ryzenix.postern.tenancy.web;

import static io.github.ryzenix.postern.support.TestApi.getAs;
import static io.github.ryzenix.postern.support.TestApi.postAs;
import static io.github.ryzenix.postern.support.TestApi.signUpAndLogIn;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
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
class OrganizationIntegrationTest {

    private static final String ACME = "{\"slug\": \"acme\", \"name\": \"Acme Inc\"}";

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private RequestIdFilter requestIdFilter;

    @Autowired
    private JdbcClient jdbc;

    private MockMvc mvc;
    private String ada;
    private String bob;

    @BeforeEach
    void setUp() throws Exception {
        mvc = TestApi.mockMvc(context, requestIdFilter);
        ada = signUpAndLogIn(mvc, "ada@example.com");
        bob = signUpAndLogIn(mvc, "bob@example.com");
    }

    @AfterEach
    void cleanUp() {
        jdbc.sql("DELETE FROM organizations").update();
        jdbc.sql("DELETE FROM users").update();
    }

    @Test
    void creatingAnOrganizationMakesTheCallerItsOwner() throws Exception {
        postAs(mvc, ada, "/v1/orgs", ACME)
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "/v1/orgs/acme"))
                .andExpect(jsonPath("$.slug").value("acme"))
                .andExpect(jsonPath("$.name").value("Acme Inc"))
                .andExpect(jsonPath("$.role").value("OWNER"));

        String role = jdbc.sql("SELECT role FROM memberships").query(String.class).single();
        assertThat(role).isEqualTo("OWNER");
    }

    @Test
    void aTakenSlugIsRejectedWithKeyTaken() throws Exception {
        postAs(mvc, ada, "/v1/orgs", ACME).andExpect(status().isCreated());

        postAs(mvc, bob, "/v1/orgs", ACME)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("KEY_TAKEN"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"Acme", "-acme", "a", "has space", "under_score"})
    void anInvalidSlugIsRejected(String slug) throws Exception {
        postAs(mvc, ada, "/v1/orgs", "{\"slug\": \"%s\", \"name\": \"Acme\"}".formatted(slug))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors[0].field").value("slug"));
    }

    @Test
    void aBlankNameIsRejected() throws Exception {
        postAs(mvc, ada, "/v1/orgs", "{\"slug\": \"acme\", \"name\": \" \"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("name"));
    }

    @Test
    void theListShowsOnlyMyOrganizations() throws Exception {
        postAs(mvc, ada, "/v1/orgs", ACME).andExpect(status().isCreated());
        postAs(mvc, ada, "/v1/orgs", "{\"slug\": \"globex\", \"name\": \"Globex\"}")
                .andExpect(status().isCreated());
        postAs(mvc, bob, "/v1/orgs", "{\"slug\": \"initech\", \"name\": \"Initech\"}")
                .andExpect(status().isCreated());

        getAs(mvc, ada, "/v1/orgs")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[*].slug").value(containsInAnyOrder("acme", "globex")));
    }

    @Test
    void aMemberCanReadTheOrganization() throws Exception {
        postAs(mvc, ada, "/v1/orgs", ACME).andExpect(status().isCreated());

        getAs(mvc, ada, "/v1/orgs/acme")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.slug").value("acme"))
                .andExpect(jsonPath("$.role").value("OWNER"));
    }

    @Test
    void aNonMemberAndAnUnknownSlugLookIdentical() throws Exception {
        postAs(mvc, ada, "/v1/orgs", ACME).andExpect(status().isCreated());

        getAs(mvc, bob, "/v1/orgs/acme")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"))
                .andExpect(jsonPath("$.detail").value("Organization not found."));
        getAs(mvc, ada, "/v1/orgs/ghost")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"))
                .andExpect(jsonPath("$.detail").value("Organization not found."));
    }

    @Test
    void withoutATokenTheAnswerIs401() throws Exception {
        mvc.perform(get("/v1/orgs"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }
}