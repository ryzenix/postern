package io.github.ryzenix.postern.sdk.service;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.ryzenix.postern.sdk.domain.SdkKeyType;
import io.github.ryzenix.postern.sdk.service.SdkKeyGenerator.GeneratedKey;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class SdkKeyGeneratorTest {

    private final SdkKeyGenerator generator = new SdkKeyGenerator();

    @ParameterizedTest
    @CsvSource({"SERVER,pst_srv_", "CLIENT,pst_cli_"})
    void aKeyIsTheTypePrefixPlus43Base64urlCharacters(SdkKeyType type, String tokenPrefix) {
        GeneratedKey key = generator.generate(type);

        assertThat(key.fullKey()).matches("^" + tokenPrefix + "[A-Za-z0-9_-]{43}$");
        assertThat(key.prefix()).isEqualTo(key.fullKey().substring(0, 12));
    }

    @Test
    void sha256HexMatchesTheKnownTestVector() {
        assertThat(SdkKeyGenerator.sha256Hex("abc"))
                .isEqualTo("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
    }

    @Test
    void theGeneratedHashIsTheSha256OfTheFullKey() {
        GeneratedKey key = generator.generate(SdkKeyType.SERVER);

        assertThat(key.hash()).isEqualTo(SdkKeyGenerator.sha256Hex(key.fullKey())).isNotEqualTo(key.fullKey());
    }

    @Test
    void everyKeyIsDifferent() {
        Set<String> keys = new HashSet<>();
        for (int i = 0; i < 200; i++) {
            keys.add(generator.generate(SdkKeyType.SERVER).fullKey());
        }

        assertThat(keys).hasSize(200);
    }

    @Test
    void toStringNeverShowsTheKey() {
        GeneratedKey key = generator.generate(SdkKeyType.SERVER);

        assertThat(key.toString()).doesNotContain(key.fullKey()).contains(key.prefix());
    }
}