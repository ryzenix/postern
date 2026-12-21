package io.github.ryzenix.postern.identity.service;

import io.github.ryzenix.postern.identity.domain.EmailAlreadyRegisteredException;
import io.github.ryzenix.postern.identity.domain.InvalidCredentialsException;
import io.github.ryzenix.postern.identity.domain.User;
import io.github.ryzenix.postern.identity.domain.UserRepository;
import io.github.ryzenix.postern.shared.error.BadRequestException;
import io.github.ryzenix.postern.shared.security.IssuedToken;
import io.github.ryzenix.postern.shared.security.TokenIssuer;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Locale;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService {

    // BCrypt ignores everything after 72 bytes, so longer passwords are refused instead of silently cut.
    private static final int MAX_PASSWORD_BYTES = 72;

    private final UserRepository users;
    private final PasswordEncoder passwordEncoder;
    private final TokenIssuer tokens;
    // A real hash of a throwaway string. Checking against it when the email is unknown makes that
    // case take as long as a wrong password, so response time does not reveal which emails exist.
    private final String dummyHash;

    public AuthService(UserRepository users, PasswordEncoder passwordEncoder, TokenIssuer tokens) {
        this.users = users;
        this.passwordEncoder = passwordEncoder;
        this.tokens = tokens;
        this.dummyHash = passwordEncoder.encode("not-a-real-password");
    }

    @Transactional
    public User register(String email, String rawPassword, String displayName) {
        if (tooLong(rawPassword)) {
            throw new BadRequestException(
                    "PASSWORD_TOO_LONG", "The password must be at most " + MAX_PASSWORD_BYTES + " bytes long.");
        }
        String normalizedEmail = normalizeEmail(email);
        if (users.existsByEmailIgnoreCase(normalizedEmail)) {
            throw new EmailAlreadyRegisteredException();
        }
        User user = new User(
                UUID.randomUUID(),
                normalizedEmail,
                passwordEncoder.encode(rawPassword),
                displayName.trim(),
                Instant.now());
        try {
            return users.saveAndFlush(user);
        } catch (DataIntegrityViolationException e) {
            // Two sign-ups with the same email at the same moment: the unique index decides.
            throw new EmailAlreadyRegisteredException();
        }
    }

    @Transactional(readOnly = true)
    public IssuedToken login(String email, String rawPassword) {
        if (tooLong(rawPassword)) {
            throw new InvalidCredentialsException();
        }
        User user = users.findByEmailIgnoreCase(normalizeEmail(email)).orElse(null);
        if (user == null) {
            passwordEncoder.matches(rawPassword, dummyHash);
            throw new InvalidCredentialsException();
        }
        if (!passwordEncoder.matches(rawPassword, user.getPasswordHash())) {
            throw new InvalidCredentialsException();
        }
        return tokens.issue(user.getId());
    }

    private static boolean tooLong(String rawPassword) {
        return rawPassword.getBytes(StandardCharsets.UTF_8).length > MAX_PASSWORD_BYTES;
    }

    private static String normalizeEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }
}