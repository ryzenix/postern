package io.github.ryzenix.postern.shared.web;

import io.github.ryzenix.postern.shared.error.BadRequestException;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.regex.Pattern;

/**
 * Cursor and limit handling for keyset-paged lists. A cursor stands for "the id of the last row you saw",
 * written in base64url so clients treat it as opaque. Only the one spelling this class hands out is accepted.
 */
public final class KeysetPaging {

    private static final Pattern WHOLE_NUMBER = Pattern.compile("[1-9][0-9]{0,17}");
    private static final Pattern DIGITS = Pattern.compile("[0-9]{1,9}");

    private KeysetPaging() {}

    public static String encode(long id) {
        return Base64.getUrlEncoder()
                .withoutPadding()
                .encodeToString(Long.toString(id).getBytes(StandardCharsets.UTF_8));
    }

    /** The id behind the cursor, or null if there is no cursor (the first page). */
    public static Long decode(String cursor) {
        if (cursor == null || cursor.isEmpty()) {
            return null;
        }
        String text;
        try {
            text = new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            throw invalidCursor();
        }
        if (!WHOLE_NUMBER.matcher(text).matches()) {
            throw invalidCursor();
        }
        long id = Long.parseLong(text);
        if (!encode(id).equals(cursor)) {
            throw invalidCursor();
        }
        return id;
    }

    /** The page size asked for, the default if none was given, or a 400 if it is not a whole number in range. */
    public static int limit(String raw, int defaultLimit, int max) {
        if (raw == null || raw.isEmpty()) {
            return defaultLimit;
        }
        if (!DIGITS.matcher(raw).matches()) {
            throw invalidLimit(max);
        }
        int value = Integer.parseInt(raw);
        if (value < 1 || value > max) {
            throw invalidLimit(max);
        }
        return value;
    }

    private static BadRequestException invalidCursor() {
        return new BadRequestException(
                "INVALID_CURSOR", "The cursor is not one this API gave you. Start again without a cursor.");
    }

    private static BadRequestException invalidLimit(int max) {
        return new BadRequestException("INVALID_LIMIT", "limit must be a whole number from 1 to " + max + ".");
    }
}