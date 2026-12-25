package io.github.ryzenix.postern.tenancy.domain;

import java.util.UUID;

/** What tenancy needs to know about a person; the identity package fills it in. */
public record UserSummary(UUID id, String email, String displayName) {}