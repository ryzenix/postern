package io.github.ryzenix.postern.tenancy.web;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record CreateEnvironmentRequest(
        @NotBlank
                @Pattern(
                        regexp = "^[a-z0-9][a-z0-9-]{1,62}$",
                        message = "must be 2 to 63 lowercase letters, digits or hyphens, starting with a letter or digit")
                String key,
        @NotBlank @Size(max = 100) String name) {}