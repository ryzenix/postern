package io.github.ryzenix.postern.flags.domain;

import io.github.ryzenix.postern.shared.error.BadRequestException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * A flag that is about to be created, checked and complete. Building one is the only way to get past the
 * rules, so everything that stores a flag can trust it.
 *
 * <p>{@link #create} fills in the defaults (a BOOLEAN flag gets its two variations) and the constructor
 * checks the final result. The constructor checks everything, so a NewFlag that exists is a valid one.
 */
public record NewFlag(
        String key,
        String name,
        String description,
        FlagType type,
        List<NewVariation> variations,
        String offVariationKey,
        String fallthroughVariationKey) {

    public static final int MIN_VARIATIONS = 2;
    public static final int MAX_VARIATIONS = 20;
    public static final int MAX_NAME_LENGTH = 200;
    public static final int MAX_DESCRIPTION_LENGTH = 2000;
    public static final int MAX_VARIATION_NAME_LENGTH = 100;
    public static final int MAX_VALUE_BYTES = 16 * 1024;

    private static final JsonMapper JSON = JsonMapper.builder().build();

    public NewFlag {
        if (!FlagKeys.isFlagKey(key)) {
            throw bad(
                    "INVALID_KEY",
                    "A flag key is 2 to 63 characters: lowercase letters, digits, '-' and '_', starting with a letter or digit.");
        }
        name = requireText(name, "name", MAX_NAME_LENGTH, "INVALID_NAME");
        description = description == null ? "" : description.strip();
        if (description.length() > MAX_DESCRIPTION_LENGTH) {
            throw bad("INVALID_DESCRIPTION", "The description can be at most " + MAX_DESCRIPTION_LENGTH + " characters.");
        }
        if (type == null) {
            throw bad("INVALID_TYPE", "The type is required: BOOLEAN, STRING, NUMBER or JSON.");
        }
        if (variations == null || variations.size() < MIN_VARIATIONS || variations.size() > MAX_VARIATIONS) {
            throw bad(
                    "INVALID_VARIATIONS",
                    "A flag needs between " + MIN_VARIATIONS + " and " + MAX_VARIATIONS + " variations.");
        }
        Set<String> keys = new HashSet<>();
        List<NewVariation> clean = new ArrayList<>();
        for (NewVariation variation : variations) {
            clean.add(checkedVariation(type, variation));
            if (!keys.add(variation.key())) {
                throw bad("INVALID_VARIATIONS", "The variation key '" + variation.key() + "' is used twice.");
            }
        }
        variations = List.copyOf(clean);
        if (!keys.contains(offVariationKey)) {
            throw bad("UNKNOWN_VARIATION", "offVariation must be the key of one of the variations.");
        }
        if (!keys.contains(fallthroughVariationKey)) {
            throw bad("UNKNOWN_VARIATION", "fallthroughVariation must be the key of one of the variations.");
        }
    }

    /**
     * Builds a NewFlag from what a client sent. A BOOLEAN flag always gets the variations {@code on} (true)
     * and {@code off} (false), the off variation {@code off} and the fallthrough {@code on}, so the client
     * must not send any of those. Every other type must send all three.
     */
    public static NewFlag create(
            String key,
            String name,
            String description,
            FlagType type,
            List<NewVariation> variations,
            String offVariation,
            String fallthroughVariation) {
        if (type == FlagType.BOOLEAN) {
            boolean sent = (variations != null && !variations.isEmpty())
                    || offVariation != null
                    || fallthroughVariation != null;
            if (sent) {
                throw bad(
                        "INVALID_VARIATIONS",
                        "A BOOLEAN flag always has the variations 'on' and 'off'. "
                                + "Leave out variations, offVariation and fallthroughVariation.");
            }
            return new NewFlag(
                    key,
                    name,
                    description,
                    type,
                    List.of(
                            new NewVariation("on", "On", JSON.readTree("true")),
                            new NewVariation("off", "Off", JSON.readTree("false"))),
                    "off",
                    "on");
        }
        return new NewFlag(key, name, description, type, variations, offVariation, fallthroughVariation);
    }

    /** Checks one variation and returns it with its name tidied. */
    private static NewVariation checkedVariation(FlagType type, NewVariation variation) {
        if (variation == null) {
            throw bad("INVALID_VARIATIONS", "A variation cannot be empty.");
        }
        if (!FlagKeys.isVariationKey(variation.key())) {
            throw bad(
                    "INVALID_VARIATIONS",
                    "A variation key is 1 to 63 characters: lowercase letters, digits, '-' and '_', "
                            + "starting with a letter or digit.");
        }
        String name = requireText(variation.name(), "variation name", MAX_VARIATION_NAME_LENGTH, "INVALID_VARIATIONS");
        JsonNode value = variation.value();
        if (value == null || value.isNull()) {
            throw bad("INVALID_VARIATION_VALUE", "The variation '" + variation.key() + "' needs a value.");
        }
        if (!type.accepts(value)) {
            throw bad(
                    "INVALID_VARIATION_VALUE",
                    "The value of the variation '" + variation.key() + "' is not a valid " + type + " value.");
        }
        if (value.toString().getBytes(StandardCharsets.UTF_8).length > MAX_VALUE_BYTES) {
            throw bad(
                    "INVALID_VARIATION_VALUE",
                    "The value of the variation '" + variation.key() + "' is larger than " + MAX_VALUE_BYTES / 1024 + " KB.");
        }
        return new NewVariation(variation.key(), name, value);
    }

    private static String requireText(String text, String what, int maxLength, String code) {
        if (text == null || text.isBlank()) {
            throw bad(code, "The " + what + " is required.");
        }
        String clean = text.strip();
        if (clean.length() > maxLength) {
            throw bad(code, "The " + what + " can be at most " + maxLength + " characters.");
        }
        return clean;
    }

    private static BadRequestException bad(String code, String message) {
        return new BadRequestException(code, message);
    }
}