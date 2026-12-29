package io.github.ryzenix.postern.flags.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.github.ryzenix.postern.shared.error.PreconditionRequiredException;
import io.github.ryzenix.postern.shared.error.StaleVersionException;
import org.junit.jupiter.api.Test;

class VersionCheckTest {

    @Test
    void theCurrentVersionIsAccepted() {
        assertThat(VersionCheck.require("\"3\"", 3L)).isEqualTo(3L);
    }

    @Test
    void aDifferentVersionIsStale() {
        StaleVersionException thrown =
                assertThrows(StaleVersionException.class, () -> VersionCheck.require("\"2\"", 3L));

        assertThat(thrown.status()).isEqualTo(412);
        assertThat(thrown.code()).isEqualTo("STALE_VERSION");
    }

    @Test
    void aMissingHeaderIsRequired() {
        assertThrows(PreconditionRequiredException.class, () -> VersionCheck.require(null, 3L));
    }

    @Test
    void anOptionalHeaderThatIsMissingGivesNothing() {
        assertThat(VersionCheck.optional(null, 3L)).isEmpty();
    }

    @Test
    void anOptionalHeaderWithTheCurrentVersionIsKept() {
        assertThat(VersionCheck.optional("\"3\"", 3L)).hasValue(3L);
    }

    @Test
    void anOptionalHeaderWithAStaleVersionIsStale() {
        assertThrows(StaleVersionException.class, () -> VersionCheck.optional("\"2\"", 3L));
    }
}