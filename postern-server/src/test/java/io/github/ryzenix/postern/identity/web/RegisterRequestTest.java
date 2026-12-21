package io.github.ryzenix.postern.identity.web;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class RegisterRequestTest {

    @Test
    void toStringNeverShowsThePassword() {
        RegisterRequest request = new RegisterRequest("ada@example.com", "secret-password-123", "Ada");
        assertThat(request.toString())
                .doesNotContain("secret-password-123")
                .contains("password=***")
                .contains("ada@example.com");
    }
}