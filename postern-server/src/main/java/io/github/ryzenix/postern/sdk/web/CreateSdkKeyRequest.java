package io.github.ryzenix.postern.sdk.web;

import io.github.ryzenix.postern.sdk.domain.SdkKeyType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record CreateSdkKeyRequest(@NotBlank @Size(max = 100) String name, @NotNull SdkKeyType type) {}