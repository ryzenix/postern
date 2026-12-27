package io.github.ryzenix.postern.flags.domain;

import java.util.regex.Pattern;

/** The key formats, kept in one place. They are the same rules the V2 migration enforces with CHECK constraints. */
public final class FlagKeys {

    /** 2 to 63 characters: lowercase letters, digits, '-' and '_', starting with a letter or a digit. */
    public static final String FLAG_KEY_REGEX = "^[a-z0-9][a-z0-9_-]{1,62}$";

    /** 1 to 63 characters, otherwise the same. */
    public static final String VARIATION_KEY_REGEX = "^[a-z0-9][a-z0-9_-]{0,62}$";

    private static final Pattern FLAG_KEY = Pattern.compile(FLAG_KEY_REGEX);
    private static final Pattern VARIATION_KEY = Pattern.compile(VARIATION_KEY_REGEX);

    private FlagKeys() {}

    public static boolean isFlagKey(String key) {
        return key != null && FLAG_KEY.matcher(key).matches();
    }

    public static boolean isVariationKey(String key) {
        return key != null && VARIATION_KEY.matcher(key).matches();
    }
}