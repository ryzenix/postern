package io.github.ryzenix.postern.tenancy.web;

import io.github.ryzenix.postern.tenancy.domain.Role;
import jakarta.validation.constraints.NotNull;

public record ChangeRoleRequest(@NotNull Role role) {}