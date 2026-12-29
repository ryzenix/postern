package io.github.ryzenix.postern.flags.web;

import jakarta.validation.constraints.NotNull;

public record ToggleRequest(@NotNull Boolean enabled) {}