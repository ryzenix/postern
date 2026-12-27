package io.github.ryzenix.postern.flags.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.ryzenix.postern.shared.error.BadRequestException;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class FlagChangesTest {

    private static void assertRejected(String code, ThrowingCallable call) {
        assertThatThrownBy(call)
                .isInstanceOfSatisfying(BadRequestException.class, e -> assertThat(e.code()).isEqualTo(code));
    }

    @Test
    void aChangeMustChangeSomething() {
        assertRejected("NOTHING_TO_UPDATE", () -> new FlagChanges(null, null));
    }

    @Test
    void aNameAloneIsEnough() {
        FlagChanges changes = new FlagChanges("Renamed", null);

        assertThat(changes.name()).isEqualTo("Renamed");
        assertThat(changes.description()).isNull();
    }

    @Test
    void aDescriptionAloneIsEnough() {
        FlagChanges changes = new FlagChanges(null, "Why it exists");

        assertThat(changes.name()).isNull();
        assertThat(changes.description()).isEqualTo("Why it exists");
    }

    @Test
    void anEmptyDescriptionClearsIt() {
        assertThat(new FlagChanges(null, "").description()).isEmpty();
    }

    @Test
    void textIsTrimmed() {
        FlagChanges changes = new FlagChanges("  Renamed ", "  why  ");

        assertThat(changes.name()).isEqualTo("Renamed");
        assertThat(changes.description()).isEqualTo("why");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   "})
    void aBlankNameIsRejected(String name) {
        assertRejected("INVALID_NAME", () -> new FlagChanges(name, null));
    }

    @Test
    void aNameOver200CharactersIsRejected() {
        assertRejected("INVALID_NAME", () -> new FlagChanges("n".repeat(201), null));
    }

    @Test
    void aNameOf200CharactersIsAccepted() {
        assertThat(new FlagChanges("n".repeat(200), null).name()).hasSize(200);
    }

    @Test
    void aDescriptionOver2000CharactersIsRejected() {
        assertRejected("INVALID_DESCRIPTION", () -> new FlagChanges(null, "d".repeat(2001)));
    }

    @Test
    void aDescriptionOf2000CharactersIsAccepted() {
        assertThat(new FlagChanges(null, "d".repeat(2000)).description()).hasSize(2000);
    }
}