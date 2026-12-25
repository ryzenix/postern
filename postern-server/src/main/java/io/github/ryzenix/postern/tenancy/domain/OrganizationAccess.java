package io.github.ryzenix.postern.tenancy.domain;

import java.time.Instant;
import java.util.UUID;

/** An organization as one particular caller sees it: the organization plus the caller's role in it. */
public record OrganizationAccess(UUID organizationId, String slug, String name, Instant createdAt, Role role) {}