package io.github.ryzenix.postern.flags.service;

import io.github.ryzenix.postern.shared.error.StaleVersionException;
import io.github.ryzenix.postern.shared.web.IfMatch;
import java.util.OptionalLong;

/** Compares the version in an If-Match header with the version the resource has now. */
final class VersionCheck {

    private VersionCheck() {}

    /**
     * @return the version the caller read
     * @throws io.github.ryzenix.postern.shared.error.PreconditionRequiredException (428) if the header is missing
     * @throws io.github.ryzenix.postern.shared.error.BadRequestException (400) if it is malformed
     * @throws StaleVersionException (412) if it is not the current version
     */
    static long require(String ifMatch, long currentVersion) {
        long expected = IfMatch.require(ifMatch);
        if (expected != currentVersion) {
            throw new StaleVersionException();
        }
        return expected;
    }

    /** Like {@link #require}, but a missing header is fine and gives an empty result. */
    static OptionalLong optional(String ifMatch, long currentVersion) {
        OptionalLong expected = IfMatch.optional(ifMatch);
        if (expected.isPresent() && expected.getAsLong() != currentVersion) {
            throw new StaleVersionException();
        }
        return expected;
    }
}