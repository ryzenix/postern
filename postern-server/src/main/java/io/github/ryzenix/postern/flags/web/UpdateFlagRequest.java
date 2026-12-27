package io.github.ryzenix.postern.flags.web;

import io.github.ryzenix.postern.flags.domain.FlagChanges;
import io.github.ryzenix.postern.flags.domain.NewFlag;
import jakarta.validation.constraints.Size;

/** The body of PATCH .../flags/{flag}. A field that is left out is left unchanged. */
public record UpdateFlagRequest(
        @Size(max = NewFlag.MAX_NAME_LENGTH) String name,
        @Size(max = NewFlag.MAX_DESCRIPTION_LENGTH) String description) {

    FlagChanges toChanges() {
        return new FlagChanges(name, description);
    }
}