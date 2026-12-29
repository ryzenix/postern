package io.github.ryzenix.postern.support;

import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import io.github.ryzenix.postern.shared.web.RequestIdFilter;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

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

    public static ResultActions postAs(MockMvc mvc, String token, String path, String json) throws Exception {
        return mvc.perform(post(path)
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json));
    }
    
    public static ResultActions patchAs(MockMvc mvc, String token, String path, String json) throws Exception {
        return mvc.perform(patch(path)
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json));
    }

    public static ResultActions deleteAs(MockMvc mvc, String token, String path) throws Exception {
        return mvc.perform(delete(path).header("Authorization", "Bearer " + token));
    }
    public static ResultActions putAs(MockMvc mvc, String token, String path, String json) throws Exception {
        return mvc.perform(put(path)
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json));
    }
}