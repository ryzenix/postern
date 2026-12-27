package io.github.ryzenix.postern.flags.web;

import io.github.ryzenix.postern.flags.domain.FlagKeys;
import io.github.ryzenix.postern.flags.domain.NewFlag;
import io.github.ryzenix.postern.flags.domain.NewVariation;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import tools.jackson.databind.JsonNode;

public record VariationRequest(
        @NotBlank
                @Pattern(
                        regexp = FlagKeys.VARIATION_KEY_REGEX,
                        message = "must be 1 to 63 characters: lowercase letters, digits, '-' and '_'")
                String key,
        @NotBlank @Size(max = NewFlag.MAX_VARIATION_NAME_LENGTH) String name,
        @NotNull JsonNode value) {

    NewVariation toNewVariation() {
        return new NewVariation(key, name, value);
    }
}