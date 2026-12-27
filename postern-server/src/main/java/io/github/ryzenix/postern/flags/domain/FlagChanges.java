package io.github.ryzenix.postern.flags.domain;

import io.github.ryzenix.postern.shared.error.BadRequestException;

/**
 * A change to the details of an existing flag. A null field means "leave it as it is"; an empty description
 * means "clear it". The key and the type never change, and variations are not editable yet.
 */
public record FlagChanges(String name, String description) {

    public FlagChanges {
        if (name == null && description == null) {
            throw new BadRequestException("NOTHING_TO_UPDATE", "Send a new name, a new description or both.");
        }
        if (name != null) {
            name = name.strip();
            if (name.isEmpty() || name.length() > NewFlag.MAX_NAME_LENGTH) {
                throw new BadRequestException(
                        "INVALID_NAME",
                        "The name is required and can be at most " + NewFlag.MAX_NAME_LENGTH + " characters.");
            }
        }
        if (description != null) {
            description = description.strip();
            if (description.length() > NewFlag.MAX_DESCRIPTION_LENGTH) {
                throw new BadRequestException(
                        "INVALID_DESCRIPTION",
                        "The description can be at most " + NewFlag.MAX_DESCRIPTION_LENGTH + " characters.");
            }
        }
    }
}