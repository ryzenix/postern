package io.github.ryzenix.postern.shared.security;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** Settings for the login tokens (JWTs). In production the secret comes from the environment. */
@ConfigurationProperties("postern.jwt")
public record JwtProperties(String secret, String issuer, Duration lifetime) {

    private static final int MIN_SECRET_BYTES = 32;

    public JwtProperties {
        if (secret == null || secret.getBytes(StandardCharsets.UTF_8).length < MIN_SECRET_BYTES) {
            // The message deliberately never includes the secret itself.
            throw new IllegalArgumentException("postern.jwt.secret must be at least " + MIN_SECRET_BYTES + " bytes");
        }
        if (issuer == null || issuer.isBlank()) {
            throw new IllegalArgumentException("postern.jwt.issuer must not be blank");
        }
        if (lifetime == null || lifetime.isZero() || lifetime.isNegative()) {
            throw new IllegalArgumentException("postern.jwt.lifetime must be positive");
        }
    }

    /** The key that signs and checks tokens (HMAC with SHA-256). */
    public SecretKey signingKey() {
        return new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
    }
}