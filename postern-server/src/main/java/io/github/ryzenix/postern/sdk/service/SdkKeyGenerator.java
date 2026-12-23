package io.github.ryzenix.postern.sdk.service;

import io.github.ryzenix.postern.sdk.domain.SdkKeyType;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;
import org.springframework.stereotype.Component;

/** Makes SDK keys: a type prefix plus 32 random bytes in base64url. */
@Component
public class SdkKeyGenerator {

    /** Enough to tell keys apart in a list (the type prefix is 8 characters, plus 4 random ones). */
    public static final int PREFIX_LENGTH = 12;

    private static final int SECRET_BYTES = 32;

    private final SecureRandom random = new SecureRandom();

    public GeneratedKey generate(SdkKeyType type) {
        byte[] bytes = new byte[SECRET_BYTES];
        random.nextBytes(bytes);
        String fullKey = type.tokenPrefix() + Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        return new GeneratedKey(fullKey, fullKey.substring(0, PREFIX_LENGTH), sha256Hex(fullKey));
    }

    /**
     * SHA-256 is enough here: the key is 256 random bits, so it cannot be guessed, and the hash must be
     * searchable (a salted slow hash such as BCrypt could not be looked up on every SDK request).
     */
    public static String sha256Hex(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is not available", e);
        }
    }

    public record GeneratedKey(String fullKey, String prefix, String hash) {

        @Override
        public String toString() {
            return "GeneratedKey[prefix=" + prefix + "]";
        }
    }
}