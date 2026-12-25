package io.github.ryzenix.postern.identity.web;

import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static io.github.ryzenix.postern.support.TestApi.postAs;

import com.jayway.jsonpath.JsonPath;
import io.github.ryzenix.postern.TestcontainersConfiguration;
import io.github.ryzenix.postern.shared.web.RequestIdFilter;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

@Tag("integration")
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class MeIntegrationTest {

    private static final String PASSWORD = "correct horse battery";

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private RequestIdFilter requestIdFilter;

    @Autowired
    private JdbcClient jdbc;

    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context)
                .addFilters(requestIdFilter)
                .apply(springSecurity())
                .build();
    }

    @AfterEach
    void cleanUp() {
        jdbc.sql("DELETE FROM organizations").update();
        jdbc.sql("DELETE FROM users").update();
    }

    @Test
    void meReturnsTheSignedInUserAndNoSecrets() throws Exception {
        String token = registerAndLogin("ada@example.com", "Ada");

        mvc.perform(get("/v1/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").isNotEmpty())
                .andExpect(jsonPath("$.email").value("ada@example.com"))
                .andExpect(jsonPath("$.displayName").value("Ada"))
                .andExpect(jsonPath("$.password").doesNotExist())
                .andExpect(jsonPath("$.passwordHash").doesNotExist());
    }

    @Test
    void eachCallerSeesOnlyTheirOwnAccount() throws Exception {
        String adaToken = registerAndLogin("ada@example.com", "Ada");
        String bobToken = registerAndLogin("bob@example.com", "Bob");

        mvc.perform(get("/v1/me").header("Authorization", "Bearer " + adaToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("ada@example.com"));
        mvc.perform(get("/v1/me").header("Authorization", "Bearer " + bobToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("bob@example.com"));
    }

    @Test
    void withoutATokenTheAnswerIs401() throws Exception {
        mvc.perform(get("/v1/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    @Test
    void aValidTokenForADeletedAccountIs401() throws Exception {
        String token = registerAndLogin("ada@example.com", "Ada");
        jdbc.sql("DELETE FROM users").update();

        mvc.perform(get("/v1/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    @Test
    void meListsMyOrganizationsWithMyRoleInEach() throws Exception {
        String ada = registerAndLogin("ada@example.com", "Ada");
        String bob = registerAndLogin("bob@example.com", "Bob");
        postAs(mvc, ada, "/v1/orgs", "{\"slug\": \"acme\", \"name\": \"Acme Inc\"}").andExpect(status().isCreated());
        postAs(mvc, bob, "/v1/orgs", "{\"slug\": \"globex\", \"name\": \"Globex\"}").andExpect(status().isCreated());
        postAs(mvc, bob, "/v1/orgs/globex/members", "{\"email\": \"ada@example.com\", \"role\": \"VIEWER\"}")
                .andExpect(status().isCreated());
        postAs(mvc, bob, "/v1/orgs", "{\"slug\": \"initech\", \"name\": \"Initech\"}")
                .andExpect(status().isCreated());

        mvc.perform(get("/v1/me").header("Authorization", "Bearer " + ada))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.memberships.length()").value(2))
                .andExpect(jsonPath("$.memberships[0].slug").value("acme"))
                .andExpect(jsonPath("$.memberships[0].role").value("OWNER"))
                .andExpect(jsonPath("$.memberships[1].slug").value("globex"))
                .andExpect(jsonPath("$.memberships[1].role").value("VIEWER"));
    }

    @Test
    void aNewUserHasNoMemberships() throws Exception {
        String token = registerAndLogin("ada@example.com", "Ada");

        mvc.perform(get("/v1/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.memberships").isArray())
                .andExpect(jsonPath("$.memberships").isEmpty());
    }
    
    private String registerAndLogin(String email, String displayName) throws Exception {
        send("/v1/auth/register", """
                {"email": "%s", "password": "%s", "displayName": "%s"}
                """.formatted(email, PASSWORD, displayName)).andExpect(status().isCreated());
        String body = send("/v1/auth/login", """
                {"email": "%s", "password": "%s"}
                """.formatted(email, PASSWORD))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        return JsonPath.read(body, "$.accessToken");
    }

    private ResultActions send(String path, String json) throws Exception {
        return mvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content(json));
    }
}