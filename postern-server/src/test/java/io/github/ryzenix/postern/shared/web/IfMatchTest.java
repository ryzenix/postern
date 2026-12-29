package io.github.ryzenix.postern.shared.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.github.ryzenix.postern.shared.error.BadRequestException;
import io.github.ryzenix.postern.shared.error.PreconditionRequiredException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class IfMatchTest {

    // ---- reading a version ----

    @Test
    void aQuotedVersionIsRead() {
        assertThat(IfMatch.require("\"42\"")).isEqualTo(42L);
    }

    @Test
    void spacesAroundTheHeaderAreIgnored() {
        assertThat(IfMatch.require("  \"7\"  ")).isEqualTo(7L);
    }

    @Test
    void theLargestVersionThatFitsIsRead() {
        assertThat(IfMatch.require("\"999999999999999999\"")).isEqualTo(999_999_999_999_999_999L);
    }

    @Test
    void zeroIsReadAsAVersionThatNeverExists() {
        assertThat(IfMatch.require("\"0\"")).isZero();
    }

    // ---- missing and malformed ----

    @Test
    void aMissingHeaderIsPreconditionRequired() {
        PreconditionRequiredException thrown =
                assertThrows(PreconditionRequiredException.class, () -> IfMatch.require(null));

        assertThat(thrown.status()).isEqualTo(428);
        assertThat(thrown.code()).isEqualTo("IF_MATCH_REQUIRED");
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "3", // no quotes
                "W/\"3\"", // a weak tag
                "*", // would switch the protection off
                "\"3\", \"4\"", // a list
                "\"\"", // quotes with nothing inside
                "\"abc\"",
                "\"-1\"",
                "\"03\"", // leading zero
                "\"1000000000000000000\"", // 19 digits: too long for a safe long
                "",
                "   "
            })
    void anythingButOneQuotedWholeNumberIsRefused(String header) {
        BadRequestException thrown = assertThrows(BadRequestException.class, () -> IfMatch.require(header));

        assertThat(thrown.status()).isEqualTo(400);
        assertThat(thrown.code()).isEqualTo("INVALID_IF_MATCH");
    }

    // ---- the optional form ----

    @Test
    void anOptionalHeaderThatIsMissingGivesNothing() {
        assertThat(IfMatch.optional(null)).isEmpty();
    }

    @Test
    void anOptionalHeaderThatIsSentIsRead() {
        assertThat(IfMatch.optional("\"5\"")).hasValue(5L);
    }

    @Test
    void anOptionalHeaderThatIsSentMustStillBeWellFormed() {
        BadRequestException thrown = assertThrows(BadRequestException.class, () -> IfMatch.optional("5"));

        assertThat(thrown.code()).isEqualTo("INVALID_IF_MATCH");
    }
}