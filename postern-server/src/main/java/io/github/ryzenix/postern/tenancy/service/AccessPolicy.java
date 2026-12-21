package io.github.ryzenix.postern.tenancy.service;

import io.github.ryzenix.postern.shared.error.ForbiddenException;
import io.github.ryzenix.postern.shared.error.NotFoundException;
import io.github.ryzenix.postern.tenancy.domain.MembershipRepository;
import io.github.ryzenix.postern.tenancy.domain.OrganizationAccess;
import io.github.ryzenix.postern.tenancy.domain.Role;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The one place that decides who may do what in an organization. Controllers never check roles themselves. */
@Service
public class AccessPolicy {

    private final MembershipRepository memberships;

    public AccessPolicy(MembershipRepository memberships) {
        this.memberships = memberships;
    }

    /**
     * A non-member and an unknown organization both get the same 404, so existence is never revealed.
     * A member with too low a role gets 403.
     */
    @Transactional(readOnly = true)
    public OrganizationAccess requireRole(UUID userId, String orgSlug, Role minimumRole) {
        OrganizationAccess access = memberships
                .findAccess(userId, orgSlug)
                .orElseThrow(() -> new NotFoundException("Organization not found."));
        if (!access.role().atLeast(minimumRole)) {
            throw new ForbiddenException("Your role does not allow this.");
        }
        return access;
    }
}