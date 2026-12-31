package io.github.ryzenix.postern.shared.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.github.ryzenix.postern.shared.error.BadRequestException;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class KeysetPagingTest {

    private static String base64(String text) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(text.getBytes(StandardCharsets.UTF_8));
    }

    private static void assertBadCursor(String cursor) {
        BadRequestException thrown = assertThrows(BadRequestException.class, () -> KeysetPaging.decode(cursor));
        assertThat(thrown.status()).isEqualTo(400);
        assertThat(thrown.code()).isEqualTo("INVALID_CURSOR");
    }

    @Test
    void aCursorIsTheIdInBase64Url() {
        assertThat(KeysetPaging.encode(42L)).isEqualTo("NDI");
    }

    @Test
    void encodingThenDecodingGivesTheSameId() {
        for (long id : new long[] {1L, 42L, 123456789012345678L}) {
            assertThat(KeysetPaging.decode(KeysetPaging.encode(id))).isEqualTo(id);
        }
    }

    @Test
    void noCursorMeansTheFirstPage() {
        assertThat(KeysetPaging.decode(null)).isNull();
        assertThat(KeysetPaging.decode("")).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"abc", "0", "-5", "012", "1.5", " 7", "1234567890123456789"})
    void aCursorThatIsNotAWholePositiveNumberIsRefused(String decoded) {
        assertBadCursor(base64(decoded));
    }

    @Test
    void aCursorThatIsNotOurSpellingIsRefused() {
        assertBadCursor("!!!");
        assertBadCursor("N");
        assertBadCursor("NDI="); // right number, but padded: we never hand that out
        assertBadCursor("NDJ"); // right number, but different trailing bits
    }

    @Test
    void theLimitDefaultsWhenMissing() {
        assertThat(KeysetPaging.limit(null, 50, 100)).isEqualTo(50);
        assertThat(KeysetPaging.limit("", 50, 100)).isEqualTo(50);
    }

    @ParameterizedTest
    @ValueSource(strings = {"1", "50", "100"})
    void aLimitInRangeIsAccepted(String raw) {
        assertThat(KeysetPaging.limit(raw, 20, 100)).isEqualTo(Integer.parseInt(raw));
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "101", "-1", "abc", "10.5", " 5", "1e2"})
    void aLimitOutOfRangeOrNotANumberIsRefused(String raw) {
        BadRequestException thrown =
                assertThrows(BadRequestException.class, () -> KeysetPaging.limit(raw, 20, 100));
        assertThat(thrown.code()).isEqualTo("INVALID_LIMIT");
    }
}