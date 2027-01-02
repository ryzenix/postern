package io.github.ryzenix.postern;

import static io.github.ryzenix.postern.support.TestApi.postAs;
import static io.github.ryzenix.postern.support.TestApi.signUpAndLogIn;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import io.github.ryzenix.postern.shared.web.RequestIdFilter;
import io.github.ryzenix.postern.support.TestApi;
import io.github.ryzenix.postern.tenancy.domain.Role;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

/**
 * One table that states who may call every endpoint. Adding an endpoint without adding a row
 * fails the build.
 */
@Tag("integration")
@SpringBootTest
@Import(TestcontainersConfiguration.class)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class AccessMatrixIntegrationTest {

    private enum Access {
        PUBLIC,
        SIGNED_IN,
        ORG_ROLE
    }

    private record Endpoint(String method, String template, Access access, Role minimum, String body) {

        private static final String UNKNOWN_ID = "00000000-0000-0000-0000-000000000001";

        String path(String org) {
            // the row that removes an environment must never remove one the other rows depend on
            String env = method.equals("DELETE") && template.endsWith("/environments/{env}") ? "no-such-env" : "prod";
            return template.replace("{org}", org)
                    .replace("{project}", "web-store")
                    .replace("{env}", env)
                    .replace("{userId}", UNKNOWN_ID)
                    .replace("{keyId}", UNKNOWN_ID)
                    .replace("{flag}", "no-such-flag");
        }

        @Override
        public String toString() {
            return method + " " + template;
        }
    }

    private static Endpoint open(String method, String template, String body) {
        return new Endpoint(method, template, Access.PUBLIC, null, body);
    }

    private static Endpoint signedIn(String method, String template, String body) {
        return new Endpoint(method, template, Access.SIGNED_IN, null, body);
    }

    private static Endpoint role(Role minimum, String method, String template, String body) {
        return new Endpoint(method, template, Access.ORG_ROLE, minimum, body);
    }

    private static final String P = "/v1/orgs/{org}/projects/{project}";

    /** The matrix. One row per endpoint. */
    private static final List<Endpoint> ENDPOINTS = List.of(
            open("GET", "/v1/ping", null),
            open("POST", "/v1/auth/register", "{}"),
            open("POST", "/v1/auth/login", "{}"),
            signedIn("GET", "/v1/me", null),
            signedIn("POST", "/v1/orgs", "{\"slug\": \"matrix-org\", \"name\": \"Matrix\"}"),
            signedIn("GET", "/v1/orgs", null),
            role(Role.VIEWER, "GET", "/v1/orgs/{org}", null),
            role(Role.VIEWER, "GET", "/v1/orgs/{org}/members", null),
            role(Role.OWNER, "POST", "/v1/orgs/{org}/members", "{\"email\": \"nobody@example.com\", \"role\": \"VIEWER\"}"),
            role(Role.OWNER, "PATCH", "/v1/orgs/{org}/members/{userId}", "{\"role\": \"VIEWER\"}"),
            role(Role.OWNER, "DELETE", "/v1/orgs/{org}/members/{userId}", null),
            role(Role.EDITOR, "POST", "/v1/orgs/{org}/projects", "{\"key\": \"matrix-project\", \"name\": \"Matrix\"}"),
            role(Role.VIEWER, "GET", "/v1/orgs/{org}/projects", null),
            role(Role.VIEWER, "GET", P, null),
            role(Role.VIEWER, "GET", P + "/environments", null),
            role(Role.OWNER, "POST", P + "/environments", "{\"key\": \"matrix-env\", \"name\": \"Matrix\"}"),
            role(Role.OWNER, "DELETE", P + "/environments/{env}", null),
            role(Role.EDITOR, "POST", P + "/environments/{env}/sdk-keys", "{\"name\": \"matrix\", \"type\": \"SERVER\"}"),
            role(Role.VIEWER, "GET", P + "/environments/{env}/sdk-keys", null),
            role(Role.EDITOR, "DELETE", P + "/environments/{env}/sdk-keys/{keyId}", null),
            role(Role.EDITOR, "POST", P + "/flags", "{\"key\": \"matrix-flag\", \"name\": \"Matrix\", \"type\": \"BOOLEAN\"}"),
            role(Role.VIEWER, "GET", P + "/flags", null),
            role(Role.VIEWER, "GET", P + "/flags/{flag}", null),
            role(Role.EDITOR, "PATCH", P + "/flags/{flag}", "{\"name\": \"Renamed\"}"),
            role(Role.EDITOR, "POST", P + "/flags/{flag}/archive", null),
            role(Role.VIEWER, "GET", P + "/flags/{flag}/environments/{env}", null),
            role(Role.EDITOR, "PUT", P + "/flags/{flag}/environments/{env}", "{\"enabled\": true}"),
            role(Role.EDITOR, "POST", P + "/flags/{flag}/environments/{env}/toggle", "{\"enabled\": true}"),
            role(Role.VIEWER, "GET", P + "/flags/{flag}/history", null),
            role(Role.OWNER, "GET", "/v1/orgs/{org}/audit-logs", null));

    static Stream<Endpoint> protectedEndpoints() {
        return ENDPOINTS.stream().filter(e -> e.access() != Access.PUBLIC);
    }

    static Stream<Endpoint> publicEndpoints() {
        return ENDPOINTS.stream().filter(e -> e.access() == Access.PUBLIC);
    }

    static Stream<Endpoint> roleEndpoints() {
        return ENDPOINTS.stream().filter(e -> e.access() == Access.ORG_ROLE);
    }

    static Stream<Arguments> belowTheMinimum() {
        return roleEndpoints().flatMap(e -> Arrays.stream(Role.values())
                .filter(r -> r.compareTo(e.minimum()) < 0)
                .map(r -> Arguments.of(e, r)));
    }

    static Stream<Arguments> atOrAboveTheMinimum() {
        return roleEndpoints().flatMap(e -> Arrays.stream(Role.values())
                .filter(r -> r.compareTo(e.minimum()) >= 0)
                .map(r -> Arguments.of(e, r)));
    }

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private RequestIdFilter requestIdFilter;

    @Autowired
    private JdbcClient jdbc;

    @Autowired
    @Qualifier("requestMappingHandlerMapping")
    private RequestMappingHandlerMapping handlerMapping;

    private MockMvc mvc;
    private final Map<Role, String> tokens = new EnumMap<>(Role.class);
    private String dan; // OWNER of dans-co, not a member of acme

    @BeforeAll
    void setUp() throws Exception {
        mvc = TestApi.mockMvc(context, requestIdFilter);
        String ada = signUpAndLogIn(mvc, "ada@example.com");
        String bob = signUpAndLogIn(mvc, "bob@example.com");
        String cara = signUpAndLogIn(mvc, "cara@example.com");
        dan = signUpAndLogIn(mvc, "dan@example.com");
        tokens.put(Role.OWNER, ada);
        tokens.put(Role.EDITOR, bob);
        tokens.put(Role.VIEWER, cara);

        postAs(mvc, ada, "/v1/orgs", "{\"slug\": \"acme\", \"name\": \"Acme Inc\"}")
                .andExpect(status().isCreated());
        postAs(mvc, ada, "/v1/orgs/acme/members", "{\"email\": \"bob@example.com\", \"role\": \"EDITOR\"}")
                .andExpect(status().isCreated());
        postAs(mvc, ada, "/v1/orgs/acme/members", "{\"email\": \"cara@example.com\", \"role\": \"VIEWER\"}")
                .andExpect(status().isCreated());
        postAs(mvc, ada, "/v1/orgs/acme/projects", "{\"key\": \"web-store\", \"name\": \"Web Store\"}")
                .andExpect(status().isCreated());
        postAs(mvc, dan, "/v1/orgs", "{\"slug\": \"dans-co\", \"name\": \"Dans Co\"}")
                .andExpect(status().isCreated());
    }

    @AfterAll
    void cleanUp() {
        jdbc.sql("DELETE FROM organizations").update();
        jdbc.sql("DELETE FROM users").update();
    }

    private ResultActions call(Endpoint endpoint, String org, String token) throws Exception {
        MockHttpServletRequestBuilder builder =
                request(HttpMethod.valueOf(endpoint.method()), endpoint.path(org));
        if (token != null) {
            builder.header("Authorization", "Bearer " + token);
        }
        if (endpoint.body() != null) {
            builder.contentType(MediaType.APPLICATION_JSON).content(endpoint.body());
        }
        return mvc.perform(builder);
    }

    /** The parts of an error body that must not differ (the request id and path may). */
    private static Map<String, Object> shape(String body) {
        Map<String, Object> json = JsonPath.parse(body).read("$");
        Map<String, Object> shape = new LinkedHashMap<>();
        for (String key : List.of("type", "title", "status", "code", "detail")) {
            shape.put(key, json.get(key));
        }
        return shape;
    }

    @Test
    void everyEndpointOfTheApplicationIsInTheMatrix() {
        Set<String> actual = new TreeSet<>();
        handlerMapping.getHandlerMethods().forEach((info, handler) -> {
            if (!handler.getBeanType().getPackageName().startsWith("io.github.ryzenix.postern")) {
                return;
            }
            for (String pattern : info.getPatternValues()) {
                if (info.getMethodsCondition().getMethods().isEmpty()) {
                    actual.add("ANY " + pattern);
                }
                for (RequestMethod method : info.getMethodsCondition().getMethods()) {
                    actual.add(method + " " + pattern);
                }
            }
        });
        Set<String> listed = ENDPOINTS.stream().map(Endpoint::toString).collect(Collectors.toCollection(TreeSet::new));

        assertThat(actual).containsExactlyInAnyOrderElementsOf(listed);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("publicEndpoints")
    void publicEndpointsNeedNoToken(Endpoint endpoint) throws Exception {
        int status = call(endpoint, "acme", null).andReturn().getResponse().getStatus();

        assertThat(status).isNotIn(401, 403).isLessThan(500);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("protectedEndpoints")
    void everyProtectedEndpointRejectsAnonymousCallers(Endpoint endpoint) throws Exception {
        call(endpoint, "acme", null).andExpect(status().isUnauthorized());
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("roleEndpoints")
    void anOutsiderCannotTellAnOrganizationFromOneThatDoesNotExist(Endpoint endpoint) throws Exception {
        String real = call(endpoint, "acme", dan)
                .andExpect(status().isNotFound())
                .andReturn()
                .getResponse()
                .getContentAsString();
        String ghost = call(endpoint, "ghost", dan)
                .andExpect(status().isNotFound())
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertThat(shape(real)).isEqualTo(shape(ghost)).containsEntry("detail", "Organization not found.");
    }

    @ParameterizedTest(name = "{0} as {1}")
    @MethodSource("belowTheMinimum")
    void aRoleBelowTheMinimumIsForbidden(Endpoint endpoint, Role role) throws Exception {
        call(endpoint, "acme", tokens.get(role))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @ParameterizedTest(name = "{0} as {1}")
    @MethodSource("atOrAboveTheMinimum")
    void theMinimumRoleAndAboveAreNotTurnedAway(Endpoint endpoint, Role role) throws Exception {
        int status = call(endpoint, "acme", tokens.get(role)).andReturn().getResponse().getStatus();

        assertThat(status).isNotIn(401, 403).isLessThan(500);
    }

    @Test
    void aProjectOfAnotherOrganizationIsNotReachableThroughMyOwn() throws Exception {
        String keyBody = postAs(mvc, tokens.get(Role.OWNER), "/v1/orgs/acme/projects/web-store/environments/prod/sdk-keys",
                        "{\"name\": \"checkout\", \"type\": \"SERVER\"}")
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        String keyId = JsonPath.read(keyBody, "$.id");
        String mine = "/v1/orgs/dans-co/projects/web-store";

        call(new Endpoint("GET", mine, Access.ORG_ROLE, Role.VIEWER, null), "dans-co", dan)
                .andExpect(status().isNotFound());
        call(new Endpoint("GET", mine + "/environments", Access.ORG_ROLE, Role.VIEWER, null), "dans-co", dan)
                .andExpect(status().isNotFound());
        call(new Endpoint("GET", mine + "/environments/prod/sdk-keys", Access.ORG_ROLE, Role.VIEWER, null), "dans-co", dan)
                .andExpect(status().isNotFound());
        call(new Endpoint("POST", mine + "/environments/prod/sdk-keys", Access.ORG_ROLE, Role.EDITOR,
                        "{\"name\": \"x\", \"type\": \"SERVER\"}"), "dans-co", dan)
                .andExpect(status().isNotFound());
        call(new Endpoint("DELETE", mine + "/environments/prod/sdk-keys/" + keyId, Access.ORG_ROLE, Role.EDITOR, null),
                        "dans-co", dan)
                .andExpect(status().isNotFound());
    }
}