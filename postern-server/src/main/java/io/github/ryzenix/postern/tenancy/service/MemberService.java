package io.github.ryzenix.postern.tenancy.service;

import io.github.ryzenix.postern.shared.error.ConflictException;
import io.github.ryzenix.postern.shared.error.NotFoundException;
import io.github.ryzenix.postern.tenancy.domain.MemberView;
import io.github.ryzenix.postern.tenancy.domain.Membership;
import io.github.ryzenix.postern.tenancy.domain.MembershipId;
import io.github.ryzenix.postern.tenancy.domain.MembershipRepository;
import io.github.ryzenix.postern.tenancy.domain.OrganizationAccess;
import io.github.ryzenix.postern.tenancy.domain.OrganizationRepository;
import io.github.ryzenix.postern.tenancy.domain.Role;
import io.github.ryzenix.postern.tenancy.domain.UserDirectory;
import io.github.ryzenix.postern.tenancy.domain.UserSummary;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class MemberService {

    private final AccessPolicy accessPolicy;
    private final OrganizationRepository organizations;
    private final MembershipRepository memberships;
    private final UserDirectory users;

    public MemberService(
            AccessPolicy accessPolicy,
            OrganizationRepository organizations,
            MembershipRepository memberships,
            UserDirectory users) {
        this.accessPolicy = accessPolicy;
        this.organizations = organizations;
        this.memberships = memberships;
        this.users = users;
    }

    @Transactional(readOnly = true)
    public List<MemberView> list(UUID callerId, String orgSlug) {
        OrganizationAccess access = accessPolicy.requireRole(callerId, orgSlug, Role.VIEWER);
        List<Membership> members = memberships.findByIdOrganizationIdOrderByCreatedAt(access.organizationId());
        Map<UUID, UserSummary> people =
                users.findAllById(members.stream().map(m -> m.getId().userId()).toList());
        return members.stream()
                .map(m -> view(m, people.get(m.getId().userId())))
                .toList();
    }

    @Transactional
    public MemberView add(UUID callerId, String orgSlug, String email, Role role) {
        OrganizationAccess access = lockedOwnerAccess(callerId, orgSlug);
        UserSummary user = users.findByEmail(email.trim().toLowerCase(Locale.ROOT))
                .orElseThrow(() -> new NotFoundException("No user with this email."));
        MembershipId id = new MembershipId(user.id(), access.organizationId());
        if (memberships.existsById(id)) {
            throw new ConflictException("CONFLICT", "This user is already a member.");
        }
        Membership member = memberships.saveAndFlush(new Membership(id, role, Instant.now()));
        return view(member, user);
    }

    @Transactional
    public MemberView changeRole(UUID callerId, String orgSlug, UUID targetUserId, Role newRole) {
        OrganizationAccess access = lockedOwnerAccess(callerId, orgSlug);
        Membership target = findMember(access.organizationId(), targetUserId);
        if (target.getRole() == Role.OWNER && newRole != Role.OWNER) {
            requireAnotherOwner(access.organizationId());
        }
        target.changeRole(newRole);
        memberships.saveAndFlush(target);
        return view(target, users.findAllById(List.of(targetUserId)).get(targetUserId));
    }

    @Transactional
    public void remove(UUID callerId, String orgSlug, UUID targetUserId) {
        OrganizationAccess access = lockedOwnerAccess(callerId, orgSlug);
        Membership target = findMember(access.organizationId(), targetUserId);
        if (target.getRole() == Role.OWNER) {
            requireAnotherOwner(access.organizationId());
        }
        memberships.delete(target);
        memberships.flush();
    }

    /**
     * Checks the caller is an OWNER, locks the organization row, then checks again. The first check turns
     * outsiders away without touching the lock; the second is the one that counts, because another owner may
     * have changed the caller's role while this request waited for the lock.
     */
    private OrganizationAccess lockedOwnerAccess(UUID callerId, String orgSlug) {
        OrganizationAccess first = accessPolicy.requireRole(callerId, orgSlug, Role.OWNER);
        organizations.lockById(first.organizationId());
        return accessPolicy.requireRole(callerId, orgSlug, Role.OWNER);
    }

    private Membership findMember(UUID organizationId, UUID userId) {
        return memberships
                .findById(new MembershipId(userId, organizationId))
                .orElseThrow(() -> new NotFoundException("Member not found."));
    }

    private void requireAnotherOwner(UUID organizationId) {
        if (memberships.countByIdOrganizationIdAndRole(organizationId, Role.OWNER) <= 1) {
            throw new ConflictException("LAST_OWNER", "An organization must keep at least one OWNER.");
        }
    }

    private static MemberView view(Membership member, UserSummary user) {
        return new MemberView(
                member.getId().userId(), user.email(), user.displayName(), member.getRole(), member.getCreatedAt());
    }
}