package io.github.ryzenix.postern.flags.web;

import io.github.ryzenix.postern.flags.domain.FlagKeys;
import io.github.ryzenix.postern.flags.domain.FlagType;
import io.github.ryzenix.postern.flags.domain.NewFlag;
import io.github.ryzenix.postern.flags.domain.NewVariation;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * The body of POST .../flags. Bean validation gives the field-by-field errors for the simple mistakes; the
 * rules that look at several fields together (variations, off and fallthrough) are in {@link NewFlag}.
 */
public record CreateFlagRequest(
        @NotBlank
                @Pattern(
                        regexp = FlagKeys.FLAG_KEY_REGEX,
                        message = "must be 2 to 63 characters: lowercase letters, digits, '-' and '_'")
                String key,
        @NotBlank @Size(max = NewFlag.MAX_NAME_LENGTH) String name,
        @Size(max = NewFlag.MAX_DESCRIPTION_LENGTH) String description,
        @NotNull FlagType type,
        @Size(max = NewFlag.MAX_VARIATIONS) List<@Valid @NotNull VariationRequest> variations,
        String offVariation,
        String fallthroughVariation) {

    NewFlag toNewFlag() {
        List<NewVariation> converted =
                variations == null ? null : variations.stream().map(VariationRequest::toNewVariation).toList();
        return NewFlag.create(key, name, description, type, converted, offVariation, fallthroughVariation);
    }
}