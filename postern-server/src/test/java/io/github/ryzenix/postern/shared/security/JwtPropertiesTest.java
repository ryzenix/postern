package io.github.ryzenix.postern.shared.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import org.junit.jupiter.api.Test;

class JwtPropertiesTest {

    private static final String SECRET_32_BYTES = "0123456789abcdef0123456789abcdef";
    private static final Duration HOUR = Duration.ofMinutes(60);

    @Test
    void acceptsASecretOfExactly32Bytes() {
        assertThatCode(() -> new JwtProperties(SECRET_32_BYTES, "postern", HOUR)).doesNotThrowAnyException();
    }

    @Test
    void rejectsASecretShorterThan32Bytes() {
        String tooShort = SECRET_32_BYTES.substring(1);
        assertThatThrownBy(() -> new JwtProperties(tooShort, "postern", HOUR))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void rejectsAMissingSecret() {
        assertThatThrownBy(() -> new JwtProperties(null, "postern", HOUR))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void rejectsABlankIssuer() {
        assertThatThrownBy(() -> new JwtProperties(SECRET_32_BYTES, " ", HOUR))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void rejectsAZeroOrNegativeLifetime() {
        assertThatThrownBy(() -> new JwtProperties(SECRET_32_BYTES, "postern", Duration.ZERO))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new JwtProperties(SECRET_32_BYTES, "postern", Duration.ofMinutes(-1)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void theErrorMessageNeverContainsTheSecret() {
        String shortSecret = "too-short-secret";
        assertThatThrownBy(() -> new JwtProperties(shortSecret, "postern", HOUR))
                .hasMessageNotContaining(shortSecret);
    }

    @Test
    void theSigningKeyUsesHmacSha256() {
        JwtProperties props = new JwtProperties(SECRET_32_BYTES, "postern", HOUR);
        assertThat(props.signingKey().getAlgorithm()).isEqualTo("HmacSHA256");
    }
}