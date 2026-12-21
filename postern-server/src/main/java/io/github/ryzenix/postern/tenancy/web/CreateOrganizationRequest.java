package io.github.ryzenix.postern.tenancy.web;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record CreateOrganizationRequest(
        @NotBlank
                @Pattern(
                        regexp = "^[a-z0-9][a-z0-9-]{1,62}$",
                        message = "must be 2 to 63 characters: lower-case letters, digits and hyphens, starting with a letter or digit")
                String slug,
        @NotBlank @Size(max = 100) String name) {}