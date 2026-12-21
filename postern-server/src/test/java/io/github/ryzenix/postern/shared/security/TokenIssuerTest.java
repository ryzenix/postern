package io.github.ryzenix.postern.shared.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.UUID;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

class TokenIssuerTest {

    private final JwtProperties properties =
            new JwtProperties("0123456789abcdef0123456789abcdef", "postern", Duration.ofMinutes(60));
    private final TokenIssuer issuer =
            new TokenIssuer(new NimbusJwtEncoder(new ImmutableSecret<>(properties.signingKey())), properties);
    private final NimbusJwtDecoder decoder = NimbusJwtDecoder.withSecretKey(properties.signingKey())
            .macAlgorithm(MacAlgorithm.HS256)
            .build();

    @Test
    void theTokenCarriesExactlyTheFourPlannedClaims() {
        UUID userId = UUID.randomUUID();

        Jwt jwt = decoder.decode(issuer.issue(userId).value());

        assertThat(jwt.getClaims().keySet()).containsExactlyInAnyOrder("sub", "iss", "iat", "exp");
        assertThat(jwt.getSubject()).isEqualTo(userId.toString());
        assertThat(jwt.getClaimAsString("iss")).isEqualTo("postern");
    }

    @Test
    void theLifetimeIsReportedInSecondsAndMatchesTheExpiry() {
        IssuedToken token = issuer.issue(UUID.randomUUID());

        Jwt jwt = decoder.decode(token.value());

        assertThat(token.expiresInSeconds()).isEqualTo(3600);
        assertThat(Duration.between(jwt.getIssuedAt(), jwt.getExpiresAt())).isEqualTo(Duration.ofMinutes(60));
    }

    @Test
    void aDecoderWithAnotherSecretRejectsTheToken() {
        String token = issuer.issue(UUID.randomUUID()).value();
        NimbusJwtDecoder other = NimbusJwtDecoder.withSecretKey(new SecretKeySpec(
                        "ffffffffffffffffffffffffffffffff".getBytes(StandardCharsets.UTF_8), "HmacSHA256"))
                .macAlgorithm(MacAlgorithm.HS256)
                .build();

        assertThatThrownBy(() -> other.decode(token)).isInstanceOf(JwtException.class);
    }
}