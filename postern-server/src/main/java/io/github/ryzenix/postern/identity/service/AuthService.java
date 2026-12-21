package io.github.ryzenix.postern.identity.service;

import io.github.ryzenix.postern.identity.domain.EmailAlreadyRegisteredException;
import io.github.ryzenix.postern.identity.domain.User;
import io.github.ryzenix.postern.identity.domain.UserRepository;
import io.github.ryzenix.postern.shared.error.BadRequestException;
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

    public AuthService(UserRepository users, PasswordEncoder passwordEncoder) {
        this.users = users;
        this.passwordEncoder = passwordEncoder;
    }

    @Transactional
    public User register(String email, String rawPassword, String displayName) {
        if (rawPassword.getBytes(StandardCharsets.UTF_8).length > MAX_PASSWORD_BYTES) {
            throw new BadRequestException(
                    "PASSWORD_TOO_LONG", "The password must be at most " + MAX_PASSWORD_BYTES + " bytes long.");
        }
        String normalizedEmail = email.trim().toLowerCase(Locale.ROOT);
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
}