package io.github.ryzenix.postern.flags.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.ryzenix.postern.shared.error.BadRequestException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class NewFlagTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private static JsonNode json(String text) {
        return JSON.readTree(text);
    }

    /** A variation whose name is its key in capitals, holding the given JSON text. */
    private static NewVariation variation(String key, String jsonValue) {
        return new NewVariation(key, key.toUpperCase(), json(jsonValue));
    }

    private static NewFlag stringFlag(List<NewVariation> variations, String off, String fallthrough) {
        return NewFlag.create("banner", "Banner", null, FlagType.STRING, variations, off, fallthrough);
    }

    private static List<NewVariation> twoStrings() {
        return List.of(variation("hello", "\"Hello\""), variation("hi", "\"Hi\""));
    }

    private static void assertRejected(String code, ThrowingCallable call) {
        assertThatThrownBy(call)
                .isInstanceOfSatisfying(BadRequestException.class, e -> assertThat(e.code()).isEqualTo(code));
    }

    // ---- BOOLEAN flags get their variations for free ----

    @Test
    void aBooleanFlagGetsOnAndOffWithTheirDefaults() {
        NewFlag flag = NewFlag.create("new-checkout", "  New checkout ", null, FlagType.BOOLEAN, null, null, null);

        assertThat(flag.variations()).extracting(NewVariation::key).containsExactly("on", "off");
        assertThat(flag.variations()).extracting(NewVariation::name).containsExactly("On", "Off");
        assertThat(flag.variations().get(0).value().toString()).isEqualTo("true");
        assertThat(flag.variations().get(1).value().toString()).isEqualTo("false");
        assertThat(flag.offVariationKey()).isEqualTo("off");
        assertThat(flag.fallthroughVariationKey()).isEqualTo("on");
        assertThat(flag.name()).isEqualTo("New checkout");
        assertThat(flag.description()).isEmpty();
    }

    @Test
    void aBooleanFlagAcceptsAnEmptyVariationList() {
        NewFlag flag = NewFlag.create("new-checkout", "New checkout", null, FlagType.BOOLEAN, List.of(), null, null);

        assertThat(flag.variations()).hasSize(2);
    }

    @Test
    void aBooleanFlagMustNotSendVariations() {
        List<NewVariation> sent = List.of(variation("yes", "true"), variation("no", "false"));

        assertRejected(
                "INVALID_VARIATIONS",
                () -> NewFlag.create("new-checkout", "N", null, FlagType.BOOLEAN, sent, null, null));
    }

    @Test
    void aBooleanFlagMustNotSendAnOffVariation() {
        assertRejected(
                "INVALID_VARIATIONS",
                () -> NewFlag.create("new-checkout", "N", null, FlagType.BOOLEAN, null, "off", null));
    }

    @Test
    void aBooleanFlagMustNotSendAFallthroughVariation() {
        assertRejected(
                "INVALID_VARIATIONS",
                () -> NewFlag.create("new-checkout", "N", null, FlagType.BOOLEAN, null, null, "on"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"\"true\"", "1"})
    void aBooleanVariationMustHoldABoolean(String value) {
        List<NewVariation> variations = List.of(variation("on", value), variation("off", value));

        assertRejected(
                "INVALID_VARIATION_VALUE",
                () -> new NewFlag("new-checkout", "N", null, FlagType.BOOLEAN, variations, "off", "on"));
    }

    // ---- the other types list their own variations ----

    @Test
    void aStringFlagKeepsItsVariationsInOrder() {
        NewFlag flag = stringFlag(twoStrings(), "hello", "hi");

        assertThat(flag.variations()).extracting(NewVariation::key).containsExactly("hello", "hi");
        assertThat(flag.offVariationKey()).isEqualTo("hello");
        assertThat(flag.fallthroughVariationKey()).isEqualTo("hi");
    }

    @ParameterizedTest
    @CsvSource(
            delimiter = ';',
            value = {"STRING;5", "STRING;true", "STRING;[]", "NUMBER;\"5\"", "NUMBER;true", "NUMBER;{}"})
    void aValueOfTheWrongKindIsRejected(FlagType type, String value) {
        List<NewVariation> variations = List.of(variation("x", value), variation("y", value));

        assertRejected(
                "INVALID_VARIATION_VALUE", () -> NewFlag.create("ab", "N", null, type, variations, "x", "y"));
    }

    @Test
    void aNumberFlagAcceptsWholeAndDecimalNumbers() {
        NewFlag flag = NewFlag.create(
                "ab", "N", null, FlagType.NUMBER, List.of(variation("x", "1"), variation("y", "2.5")), "x", "y");

        assertThat(flag.variations()).hasSize(2);
    }

    @ParameterizedTest
    @ValueSource(strings = {"{\"a\": 1}", "[1, 2]", "\"text\"", "5", "true"})
    void aJsonFlagAcceptsAnyValue(String value) {
        NewFlag flag = NewFlag.create(
                "ab", "N", null, FlagType.JSON, List.of(variation("x", value), variation("y", value)), "x", "y");

        assertThat(flag.variations()).hasSize(2);
    }

    // ---- values must exist ----

    @Test
    void aJsonNullIsNotAValue() {
        assertRejected(
                "INVALID_VARIATION_VALUE",
                () -> stringFlag(List.of(variation("x", "null"), variation("y", "\"a\"")), "x", "y"));
    }

    @Test
    void aMissingValueIsNotAValue() {
        assertRejected(
                "INVALID_VARIATION_VALUE",
                () -> stringFlag(List.of(new NewVariation("x", "X", null), variation("y", "\"a\"")), "x", "y"));
    }

    @Test
    void aJsonFlagCannotUseNullEither() {
        assertRejected(
                "INVALID_VARIATION_VALUE",
                () -> NewFlag.create(
                        "ab", "N", null, FlagType.JSON, List.of(variation("x", "null"), variation("y", "1")), "x", "y"));
    }

    @Test
    void aValueOverSixteenKilobytesIsRejected() {
        String big = "\"" + "x".repeat(16 * 1024) + "\"";

        assertRejected(
                "INVALID_VARIATION_VALUE",
                () -> NewFlag.create(
                        "ab", "N", null, FlagType.JSON, List.of(variation("x", big), variation("y", "1")), "x", "y"));
    }

    @Test
    void aValueOfExactlySixteenKilobytesIsAccepted() {
        String edge = "\"" + "x".repeat(16 * 1024 - 2) + "\"";

        NewFlag flag = NewFlag.create(
                "ab", "N", null, FlagType.JSON, List.of(variation("x", edge), variation("y", "1")), "x", "y");

        assertThat(flag.variations()).hasSize(2);
    }

    // ---- how many variations, and their keys ----

    @Test
    void oneVariationIsNotEnough() {
        assertRejected("INVALID_VARIATIONS", () -> stringFlag(List.of(variation("x", "\"a\"")), "x", "x"));
    }

    @Test
    void aNonBooleanFlagMustListItsVariations() {
        assertRejected("INVALID_VARIATIONS", () -> stringFlag(null, "x", "x"));
    }

    @Test
    void twentyVariationsAreAllowedAndTwentyOneAreNot() {
        List<NewVariation> variations = new ArrayList<>();
        for (int i = 0; i < 21; i++) {
            variations.add(variation("v" + i, "\"a\""));
        }

        assertThat(stringFlag(variations.subList(0, 20), "v0", "v1").variations()).hasSize(20);
        assertRejected("INVALID_VARIATIONS", () -> stringFlag(variations, "v0", "v1"));
    }

    @Test
    void twoVariationsAreTheMinimum() {
        assertThat(stringFlag(twoStrings(), "hello", "hi").variations()).hasSize(2);
    }

    @Test
    void variationKeysMustBeUnique() {
        assertRejected(
                "INVALID_VARIATIONS",
                () -> stringFlag(List.of(variation("x", "\"a\""), variation("x", "\"b\"")), "x", "x"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"Bad", "-x", "has space", "", "a.b"})
    void aBadVariationKeyIsRejected(String key) {
        List<NewVariation> variations = List.of(new NewVariation(key, "Name", json("\"a\"")), variation("y", "\"b\""));

        assertRejected("INVALID_VARIATIONS", () -> stringFlag(variations, key, "y"));
    }

    @Test
    void aVariationKeyCanBeOneCharacter() {
        NewFlag flag = stringFlag(List.of(variation("a", "\"a\""), variation("b", "\"b\"")), "a", "b");

        assertThat(flag.variations()).hasSize(2);
    }

    @Test
    void aNullVariationInTheListIsRejected() {
        List<NewVariation> variations = Arrays.asList(variation("x", "\"a\""), null);

        assertRejected("INVALID_VARIATIONS", () -> stringFlag(variations, "x", "x"));
    }

    @Test
    void aVariationNeedsAName() {
        List<NewVariation> variations =
                List.of(new NewVariation("x", "  ", json("\"a\"")), variation("y", "\"b\""));

        assertRejected("INVALID_VARIATIONS", () -> stringFlag(variations, "x", "y"));
    }

    @Test
    void aVariationNameIsTrimmed() {
        List<NewVariation> variations =
                List.of(new NewVariation("x", " X ", json("\"a\"")), variation("y", "\"b\""));

        assertThat(stringFlag(variations, "x", "y").variations().get(0).name()).isEqualTo("X");
    }

    // ---- the off and fallthrough variations must exist ----

    @Test
    void theOffVariationMustBeOneOfTheVariations() {
        assertRejected("UNKNOWN_VARIATION", () -> stringFlag(twoStrings(), "nope", "hi"));
    }

    @Test
    void theFallthroughVariationMustBeOneOfTheVariations() {
        assertRejected("UNKNOWN_VARIATION", () -> stringFlag(twoStrings(), "hello", "nope"));
    }

    @Test
    void aNonBooleanFlagMustSendAnOffVariation() {
        assertRejected("UNKNOWN_VARIATION", () -> stringFlag(twoStrings(), null, "hi"));
    }

    @Test
    void aNonBooleanFlagMustSendAFallthroughVariation() {
        assertRejected("UNKNOWN_VARIATION", () -> stringFlag(twoStrings(), "hello", null));
    }

    // ---- the flag's own fields ----

    @ParameterizedTest
    @ValueSource(strings = {"Flag", "-flag", "a", "has space", "a.b", "flag!", ""})
    void aBadFlagKeyIsRejected(String key) {
        assertRejected(
                "INVALID_KEY", () -> NewFlag.create(key, "N", null, FlagType.BOOLEAN, null, null, null));
    }

    @Test
    void aFlagKeyOf64CharactersIsRejected() {
        assertRejected(
                "INVALID_KEY",
                () -> NewFlag.create("b".repeat(64), "N", null, FlagType.BOOLEAN, null, null, null));
    }

    @Test
    void aMissingFlagKeyIsRejected() {
        assertRejected("INVALID_KEY", () -> NewFlag.create(null, "N", null, FlagType.BOOLEAN, null, null, null));
    }

    @ParameterizedTest
    @ValueSource(strings = {"new-checkout", "new_checkout", "ab", "42", "a1_b-2"})
    void aGoodFlagKeyIsAccepted(String key) {
        assertThat(NewFlag.create(key, "N", null, FlagType.BOOLEAN, null, null, null).key())
                .isEqualTo(key);
    }

    @Test
    void aFlagKeyOf63CharactersIsAccepted() {
        String key = "a".repeat(63);

        assertThat(NewFlag.create(key, "N", null, FlagType.BOOLEAN, null, null, null).key())
                .isEqualTo(key);
    }

    @Test
    void aBlankNameIsRejected() {
        assertRejected("INVALID_NAME", () -> NewFlag.create("ab", "   ", null, FlagType.BOOLEAN, null, null, null));
    }

    @Test
    void aMissingNameIsRejected() {
        assertRejected("INVALID_NAME", () -> NewFlag.create("ab", null, null, FlagType.BOOLEAN, null, null, null));
    }

    @Test
    void aNameOver200CharactersIsRejected() {
        assertRejected(
                "INVALID_NAME",
                () -> NewFlag.create("ab", "n".repeat(201), null, FlagType.BOOLEAN, null, null, null));
    }

    @Test
    void aNameOf200CharactersIsAccepted() {
        assertThat(NewFlag.create("ab", "n".repeat(200), null, FlagType.BOOLEAN, null, null, null).name())
                .hasSize(200);
    }

    @Test
    void aDescriptionOver2000CharactersIsRejected() {
        assertRejected(
                "INVALID_DESCRIPTION",
                () -> NewFlag.create("ab", "N", "d".repeat(2001), FlagType.BOOLEAN, null, null, null));
    }

    @Test
    void aDescriptionIsTrimmed() {
        assertThat(NewFlag.create("ab", "N", "  why  ", FlagType.BOOLEAN, null, null, null).description())
                .isEqualTo("why");
    }

    @Test
    void aMissingTypeIsRejected() {
        assertRejected("INVALID_TYPE", () -> NewFlag.create("ab", "N", null, null, null, null, null));
    }

    @Test
    void theVariationListCannotBeChangedAfterwards() {
        NewFlag flag = NewFlag.create("ab", "N", null, FlagType.BOOLEAN, null, null, null);

        assertThatThrownBy(() -> flag.variations().add(variation("extra", "true")))
                .isInstanceOf(UnsupportedOperationException.class);
    }
}