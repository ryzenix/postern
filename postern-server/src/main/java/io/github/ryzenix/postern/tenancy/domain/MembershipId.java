package io.github.ryzenix.postern.tenancy.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.io.Serializable;
import java.util.UUID;

/** The key of a membership: one row per person per organization. */
@Embeddable
public record MembershipId(
        @Column(name = "user_id") UUID userId, @Column(name = "organization_id") UUID organizationId)
        implements Serializable {}