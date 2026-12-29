package io.github.ryzenix.postern.shared.web;

import io.github.ryzenix.postern.shared.error.BadRequestException;
import io.github.ryzenix.postern.shared.error.PreconditionRequiredException;
import java.util.OptionalLong;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads the {@code If-Match} header, which says "change this only if it is still this version".
 *
 * <p>Only one form is accepted: a single whole number in quotes, exactly as the {@code ETag} header
 * of a response shows it ({@code "3"}). Weak tags ({@code W/"3"}), {@code *} and lists of tags are
 * refused: a version check must be exact, and {@code *} would switch the protection off.
 */
public final class IfMatch {

    // A whole number without leading zeros and with at most 18 digits, so it always fits in a long.
    private static final Pattern QUOTED_VERSION = Pattern.compile("\"(0|[1-9][0-9]{0,17})\"");

    private IfMatch() {}

    /**
     * @return the version the client says it is changing
     * @throws PreconditionRequiredException (428) if the header is missing
     * @throws BadRequestException (400) if it is not one quoted whole number
     */
    public static long require(String header) {
        if (header == null) {
            throw new PreconditionRequiredException();
        }
        return parse(header);
    }

    /** Like {@link #require}, but a missing header is fine and gives an empty result. */
    public static OptionalLong optional(String header) {
        return header == null ? OptionalLong.empty() : OptionalLong.of(parse(header));
    }

    private static long parse(String header) {
        Matcher matcher = QUOTED_VERSION.matcher(header.strip());
        if (!matcher.matches()) {
            throw new BadRequestException(
                    "INVALID_IF_MATCH", "If-Match must be one version in quotes, such as If-Match: \"3\".");
        }
        return Long.parseLong(matcher.group(1));
    }
}