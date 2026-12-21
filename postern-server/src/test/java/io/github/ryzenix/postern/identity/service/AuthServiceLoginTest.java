package io.github.ryzenix.postern.identity.service;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.ryzenix.postern.identity.domain.InvalidCredentialsException;
import io.github.ryzenix.postern.identity.domain.User;
import io.github.ryzenix.postern.identity.domain.UserRepository;
import io.github.ryzenix.postern.shared.security.TokenIssuer;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;

class AuthServiceLoginTest {

    private final UserRepository users = mock(UserRepository.class);
    private final PasswordEncoder passwordEncoder = mock(PasswordEncoder.class);
    private final TokenIssuer tokens = mock(TokenIssuer.class);
    private final AuthService auth = new AuthService(users, passwordEncoder, tokens);

    @Test
    void anUnknownEmailStillSpendsAHashCheck() {
        when(users.findByEmailIgnoreCase("nobody@example.com")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> auth.login("nobody@example.com", "some-password-1"))
                .isInstanceOf(InvalidCredentialsException.class);

        verify(passwordEncoder).matches(eq("some-password-1"), any());
        verifyNoInteractions(tokens);
    }

    @Test
    void aWrongPasswordFailsWithTheSameMessageAndIssuesNoToken() {
        User user = new User(UUID.randomUUID(), "ada@example.com", "stored-hash", "Ada", Instant.now());
        when(users.findByEmailIgnoreCase("ada@example.com")).thenReturn(Optional.of(user));
        when(passwordEncoder.matches("wrong-password-1", "stored-hash")).thenReturn(false);

        assertThatThrownBy(() -> auth.login("ada@example.com", "wrong-password-1"))
                .isInstanceOf(InvalidCredentialsException.class)
                .hasMessage("Email or password is incorrect.");

        verifyNoInteractions(tokens);
    }
}