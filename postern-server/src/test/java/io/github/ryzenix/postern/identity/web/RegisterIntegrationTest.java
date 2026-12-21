package io.github.ryzenix.postern.identity.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.ryzenix.postern.TestcontainersConfiguration;
import io.github.ryzenix.postern.shared.web.RequestIdFilter;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

@Tag("integration")
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class RegisterIntegrationTest {

    private static final String PASSWORD = "correct horse battery";

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private RequestIdFilter requestIdFilter;

    @Autowired
    private JdbcClient jdbc;

    @Autowired
    private PasswordEncoder passwordEncoder;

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
        jdbc.sql("DELETE FROM users").update();
    }

    @Test
    void registeringCreatesAnAccountAndNeverReturnsThePassword() throws Exception {
        register("ada@example.com", PASSWORD, "Ada")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNotEmpty())
                .andExpect(jsonPath("$.email").value("ada@example.com"))
                .andExpect(jsonPath("$.displayName").value("Ada"))
                .andExpect(jsonPath("$.createdAt").isNotEmpty())
                .andExpect(jsonPath("$.password").doesNotExist())
                .andExpect(jsonPath("$.passwordHash").doesNotExist());
    }

    @Test
    void theStoredPasswordIsABcryptHashAndNotThePassword() throws Exception {
        register("ada@example.com", PASSWORD, "Ada").andExpect(status().isCreated());

        String hash = jdbc.sql("SELECT password_hash FROM users WHERE email = ?")
                .params("ada@example.com")
                .query(String.class)
                .single();

        assertThat(hash).startsWith("$2").isNotEqualTo(PASSWORD);
        assertThat(passwordEncoder.matches(PASSWORD, hash)).isTrue();
        assertThat(passwordEncoder.matches("some other password", hash)).isFalse();
    }

    @Test
    void theEmailIsStoredInLowerCase() throws Exception {
        register("Ada@Example.COM", PASSWORD, "Ada").andExpect(status().isCreated());

        String stored = jdbc.sql("SELECT email FROM users").query(String.class).single();
        assertThat(stored).isEqualTo("ada@example.com");
    }

    @Test
    void aSecondRegistrationWithTheSameEmailInAnotherCaseIsRejected() throws Exception {
        register("ada@example.com", PASSWORD, "Ada").andExpect(status().isCreated());

        register("ADA@example.com", PASSWORD, "Someone else")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("EMAIL_ALREADY_REGISTERED"));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            not-an-email    | correct horse battery | Ada | email
            ada@example.com | tiny-pw               | Ada | password
            ada@example.com | correct horse battery | ''  | displayName
            """)
    void invalidInputIsRejectedWithoutEchoingTheValues(
            String email, String password, String displayName, String badField) throws Exception {
        String response = register(email, password, displayName)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors[0].field").value(badField))
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertThat(response).doesNotContain(password);
    }

    @Test
    void aPasswordOver72BytesIsRejectedEvenWhenItHasFewCharacters() throws Exception {
        String emojiPassword = "\uD83D\uDE00".repeat(19); // 38 characters, but 76 bytes in UTF-8
        register("ada@example.com", emojiPassword, "Ada")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PASSWORD_TOO_LONG"));
    }

    private ResultActions register(String email, String password, String displayName) throws Exception {
        String json = """
                {"email": "%s", "password": "%s", "displayName": "%s"}
                """.formatted(email, password, displayName);
        return mvc.perform(post("/v1/auth/register").contentType(MediaType.APPLICATION_JSON).content(json));
    }
}