package io.github.ryzenix.postern.support;

import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import io.github.ryzenix.postern.shared.web.RequestIdFilter;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/** Small helpers shared by the integration tests. */
public final class TestApi {

    public static final String PASSWORD = "correct horse battery";

    private TestApi() {}

    public static MockMvc mockMvc(WebApplicationContext context, RequestIdFilter requestIdFilter) {
        return MockMvcBuilders.webAppContextSetup(context)
                .addFilters(requestIdFilter)
                .apply(springSecurity())
                .build();
    }

    /** Registers a user, logs in, and returns a valid access token for them. */
    public static String signUpAndLogIn(MockMvc mvc, String email) throws Exception {
        String credentials = "\"email\": \"%s\", \"password\": \"%s\"".formatted(email, PASSWORD);
        mvc.perform(post("/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{" + credentials + ", \"displayName\": \"Test User\"}"))
                .andExpect(status().isCreated());
        String body = mvc.perform(post("/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{" + credentials + "}"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        return JsonPath.read(body, "$.accessToken");
    }

    public static ResultActions getAs(MockMvc mvc, String token, String path) throws Exception {
        return mvc.perform(get(path).header("Authorization", "Bearer " + token));
    }

    /** The ETag of the resource at the path as this user sees it, or null if they cannot read it. */
    public static String etagOf(MockMvc mvc, String token, String path) throws Exception {
        return mvc.perform(get(path).header("Authorization", "Bearer " + token))
                .andReturn()
                .getResponse()
                .getHeader("ETag");
    }

    public static ResultActions postAs(MockMvc mvc, String token, String path, String json) throws Exception {
        return postAs(mvc, token, path, json, null);
    }

    /** A POST that sends the given If-Match header, or none if {@code ifMatch} is null. */
    public static ResultActions postAs(MockMvc mvc, String token, String path, String json, String ifMatch)
            throws Exception {
        return mvc.perform(withIfMatch(
                post(path)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json),
                ifMatch));
    }

    /** Like a client that always re-reads first: sends the current ETag of the resource as If-Match. */
    public static ResultActions patchAs(MockMvc mvc, String token, String path, String json) throws Exception {
        return patchAs(mvc, token, path, json, etagOf(mvc, token, path));
    }

    /** A PATCH that sends the given If-Match header, or none if {@code ifMatch} is null. */
    public static ResultActions patchAs(MockMvc mvc, String token, String path, String json, String ifMatch)
            throws Exception {
        return mvc.perform(withIfMatch(
                patch(path)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json),
                ifMatch));
    }

    /** Like a client that always re-reads first: sends the current ETag of the resource as If-Match. */
    public static ResultActions putAs(MockMvc mvc, String token, String path, String json) throws Exception {
        return putAs(mvc, token, path, json, etagOf(mvc, token, path));
    }

    /** A PUT that sends the given If-Match header, or none if {@code ifMatch} is null. */
    public static ResultActions putAs(MockMvc mvc, String token, String path, String json, String ifMatch)
            throws Exception {
        return mvc.perform(withIfMatch(
                put(path)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json),
                ifMatch));
    }

    /** Archives the flag at the path after reading its current ETag. */
    public static ResultActions archiveAs(MockMvc mvc, String token, String flagPath) throws Exception {
        return archiveAs(mvc, token, flagPath, etagOf(mvc, token, flagPath));
    }

    /** Archives the flag at the path with the given If-Match header, or none if {@code ifMatch} is null. */
    public static ResultActions archiveAs(MockMvc mvc, String token, String flagPath, String ifMatch)
            throws Exception {
        return postAs(mvc, token, flagPath + "/archive", "", ifMatch);
    }

    public static ResultActions deleteAs(MockMvc mvc, String token, String path) throws Exception {
        return mvc.perform(delete(path).header("Authorization", "Bearer " + token));
    }

    private static MockHttpServletRequestBuilder withIfMatch(MockHttpServletRequestBuilder request, String ifMatch) {
        return ifMatch == null ? request : request.header("If-Match", ifMatch);
    }
}