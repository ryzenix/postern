package io.github.ryzenix.postern.sdk.web;

import static io.github.ryzenix.postern.support.TestApi.deleteAs;
import static io.github.ryzenix.postern.support.TestApi.getAs;
import static io.github.ryzenix.postern.support.TestApi.postAs;
import static io.github.ryzenix.postern.support.TestApi.signUpAndLogIn;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.matchesPattern;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import io.github.ryzenix.postern.TestcontainersConfiguration;
import io.github.ryzenix.postern.sdk.service.SdkKeyGenerator;
import io.github.ryzenix.postern.shared.web.RequestIdFilter;
import io.github.ryzenix.postern.support.TestApi;
import java.util.Map;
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
class SdkKeyIntegrationTest {

    private static final String PROJECT = "/v1/orgs/acme/projects/web-store";
    private static final String KEYS = PROJECT + "/environments/prod/sdk-keys";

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
        postAs(mvc, ada, PROJECT.replace("/web-store", ""), "{\"key\": \"web-store\", \"name\": \"Web Store\"}")
                .andExpect(status().isCreated());
    }

    @AfterEach
    void cleanUp() {
        jdbc.sql("DELETE FROM organizations").update();
        jdbc.sql("DELETE FROM users").update();
    }

    private String createKeyAs(String token, String name, String type) throws Exception {
        return postAs(mvc, token, KEYS, "{\"name\": \"%s\", \"type\": \"%s\"}".formatted(name, type))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
    }

    @Test
    void anEditorCreatesAServerKeyAndSeesTheFullKeyOnce() throws Exception {
        postAs(mvc, bob, KEYS, "{\"name\": \"checkout\", \"type\": \"SERVER\"}")
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", startsWith(KEYS + "/")))
                .andExpect(header().string("Cache-Control", containsString("no-store")))
                .andExpect(jsonPath("$.key").value(matchesPattern("^pst_srv_[A-Za-z0-9_-]{43}$")))
                .andExpect(jsonPath("$.prefix").value(matchesPattern("^pst_srv_[A-Za-z0-9_-]{4}$")))
                .andExpect(jsonPath("$.type").value("SERVER"))
                .andExpect(jsonPath("$.name").value("checkout"));

        getAs(mvc, cara, KEYS)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].name").value("checkout"))
                .andExpect(jsonPath("$[0].prefix").isNotEmpty())
                .andExpect(jsonPath("$[0].key").doesNotExist())
                .andExpect(jsonPath("$[0].keyHash").doesNotExist());
    }

    @Test
    void aClientKeyStartsWithPstCli() throws Exception {
        postAs(mvc, ada, KEYS, "{\"name\": \"web app\", \"type\": \"CLIENT\"}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.key").value(matchesPattern("^pst_cli_[A-Za-z0-9_-]{43}$")))
                .andExpect(jsonPath("$.type").value("CLIENT"));
    }

    @Test
    void theDatabaseHoldsOnlyTheHashAndThePrefix() throws Exception {
        String body = createKeyAs(ada, "checkout", "SERVER");
        String fullKey = JsonPath.read(body, "$.key");

        Map<String, Object> row = jdbc.sql("SELECT key_hash, key_prefix FROM sdk_keys")
                .query()
                .singleRow();

        assertThat(row.get("key_hash")).isEqualTo(SdkKeyGenerator.sha256Hex(fullKey)).isNotEqualTo(fullKey);
        assertThat(row.get("key_prefix")).isEqualTo(fullKey.substring(0, 12));
    }

    @Test
    void aViewerCannotCreateAKey() throws Exception {
        postAs(mvc, cara, KEYS, "{\"name\": \"checkout\", \"type\": \"SERVER\"}")
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void anOutsiderGets404ForCreateListAndRevoke() throws Exception {
        String id = JsonPath.read(createKeyAs(ada, "checkout", "SERVER"), "$.id");

        postAs(mvc, dan, KEYS, "{\"name\": \"x\", \"type\": \"SERVER\"}").andExpect(status().isNotFound());
        getAs(mvc, dan, KEYS).andExpect(status().isNotFound());
        deleteAs(mvc, dan, KEYS + "/" + id).andExpect(status().isNotFound());
    }

    @Test
    void theListShowsTheNewestKeyFirst() throws Exception {
        createKeyAs(ada, "first", "SERVER");
        createKeyAs(ada, "second", "CLIENT");

        getAs(mvc, cara, KEYS)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].name").value("second"))
                .andExpect(jsonPath("$[1].name").value("first"));
    }

    @Test
    void anEditorCanRevokeAKeyAndRepeatingItIsHarmless() throws Exception {
        String id = JsonPath.read(createKeyAs(ada, "checkout", "SERVER"), "$.id");

        deleteAs(mvc, bob, KEYS + "/" + id).andExpect(status().isNoContent());
        getAs(mvc, cara, KEYS).andExpect(jsonPath("$[0].revokedAt").isNotEmpty());
        deleteAs(mvc, bob, KEYS + "/" + id).andExpect(status().isNoContent());

        Long rows = jdbc.sql("SELECT count(*) FROM sdk_keys").query(Long.class).single();
        assertThat(rows).isEqualTo(1L);
    }

    @Test
    void aViewerCannotRevokeAKey() throws Exception {
        String id = JsonPath.read(createKeyAs(ada, "checkout", "SERVER"), "$.id");

        deleteAs(mvc, cara, KEYS + "/" + id)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void aKeyFromAnotherEnvironmentIsNotFound() throws Exception {
        String id = JsonPath.read(createKeyAs(ada, "checkout", "SERVER"), "$.id");

        deleteAs(mvc, ada, PROJECT + "/environments/dev/sdk-keys/" + id)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("SDK key not found."));
        deleteAs(mvc, ada, KEYS + "/" + UUID.randomUUID())
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("SDK key not found."));
    }

    @Test
    void anUnknownEnvironmentIsNotFound() throws Exception {
        postAs(mvc, ada, PROJECT + "/environments/ghost/sdk-keys", "{\"name\": \"x\", \"type\": \"SERVER\"}")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("Environment not found."));
    }

    @Test
    void aBlankNameIsRejected() throws Exception {
        postAs(mvc, ada, KEYS, "{\"name\": \" \", \"type\": \"SERVER\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors[0].field").value("name"));
    }

    @Test
    void anUnknownTypeIsRejected() throws Exception {
        postAs(mvc, ada, KEYS, "{\"name\": \"x\", \"type\": \"ADMIN\"}").andExpect(status().isBadRequest());
    }
}