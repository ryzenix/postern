package io.github.ryzenix.postern.tenancy.service;

import io.github.ryzenix.postern.shared.error.ConflictException;
import io.github.ryzenix.postern.tenancy.domain.Membership;
import io.github.ryzenix.postern.tenancy.domain.MembershipId;
import io.github.ryzenix.postern.tenancy.domain.MembershipRepository;
import io.github.ryzenix.postern.tenancy.domain.Organization;
import io.github.ryzenix.postern.tenancy.domain.OrganizationAccess;
import io.github.ryzenix.postern.tenancy.domain.OrganizationRepository;
import io.github.ryzenix.postern.tenancy.domain.Role;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OrganizationService {

    private final OrganizationRepository organizations;
    private final MembershipRepository memberships;

    public OrganizationService(OrganizationRepository organizations, MembershipRepository memberships) {
        this.organizations = organizations;
        this.memberships = memberships;
    }

    /** Creates the organization and makes the caller its OWNER, in one transaction. */
    @Transactional
    public OrganizationAccess create(UUID creatorId, String slug, String name) {
        if (organizations.existsBySlug(slug)) {
            throw slugTaken();
        }
        Instant now = Instant.now();
        Organization organization = new Organization(UUID.randomUUID(), slug, name.trim(), now);
        try {
            organizations.saveAndFlush(organization);
        } catch (DataIntegrityViolationException e) {
            // Two creations of the same slug at the same moment: the unique constraint decides.
            throw slugTaken();
        }
        memberships.saveAndFlush(
                new Membership(new MembershipId(creatorId, organization.getId()), Role.OWNER, now));
        return new OrganizationAccess(organization.getId(), slug, organization.getName(), now, Role.OWNER);
    }

    @Transactional(readOnly = true)
    public List<OrganizationAccess> listFor(UUID userId) {
        return memberships.findAccessibleTo(userId);
    }

    private static ConflictException slugTaken() {
        return new ConflictException("KEY_TAKEN", "An organization with this slug already exists.");
    }
}