package io.github.ryzenix.postern.tenancy.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.ryzenix.postern.shared.error.ConflictException;
import io.github.ryzenix.postern.shared.error.ForbiddenException;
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
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class MemberServiceTest {

    private final AccessPolicy accessPolicy = mock(AccessPolicy.class);
    private final OrganizationRepository organizations = mock(OrganizationRepository.class);
    private final MembershipRepository memberships = mock(MembershipRepository.class);
    private final UserDirectory users = mock(UserDirectory.class);
    private final MemberService service = new MemberService(accessPolicy, organizations, memberships, users);

    private final UUID caller = UUID.randomUUID();
    private final UUID orgId = UUID.randomUUID();
    private final UUID targetId = UUID.randomUUID();
    private final UserSummary bob = new UserSummary(targetId, "bob@example.com", "Bob");

    @BeforeEach
    void setUp() {
        OrganizationAccess ownerAccess = new OrganizationAccess(orgId, "acme", "Acme", Instant.now(), Role.OWNER);
        when(accessPolicy.requireRole(caller, "acme", Role.OWNER)).thenReturn(ownerAccess);
        when(users.findAllById(any())).thenReturn(Map.of(targetId, bob));
    }

    private Membership targetWithRole(Role role) {
        Membership target = new Membership(new MembershipId(targetId, orgId), role, Instant.now());
        when(memberships.findById(new MembershipId(targetId, orgId))).thenReturn(Optional.of(target));
        return target;
    }

    @Test
    void demotingTheLastOwnerIsRejected() {
        Membership target = targetWithRole(Role.OWNER);
        when(memberships.countByIdOrganizationIdAndRole(orgId, Role.OWNER)).thenReturn(1L);

        assertThatThrownBy(() -> service.changeRole(caller, "acme", targetId, Role.EDITOR))
                .isInstanceOfSatisfying(
                        ConflictException.class, e -> assertThat(e.code()).isEqualTo("LAST_OWNER"));
        assertThat(target.getRole()).isEqualTo(Role.OWNER);
    }

    @Test
    void removingTheLastOwnerIsRejected() {
        targetWithRole(Role.OWNER);
        when(memberships.countByIdOrganizationIdAndRole(orgId, Role.OWNER)).thenReturn(1L);

        assertThatThrownBy(() -> service.remove(caller, "acme", targetId))
                .isInstanceOfSatisfying(
                        ConflictException.class, e -> assertThat(e.code()).isEqualTo("LAST_OWNER"));
        verify(memberships, never()).delete(any(Membership.class));
    }

    @Test
    void demotingOneOfSeveralOwnersWorks() {
        Membership target = targetWithRole(Role.OWNER);
        when(memberships.countByIdOrganizationIdAndRole(orgId, Role.OWNER)).thenReturn(2L);

        MemberView view = service.changeRole(caller, "acme", targetId, Role.EDITOR);

        assertThat(target.getRole()).isEqualTo(Role.EDITOR);
        assertThat(view.role()).isEqualTo(Role.EDITOR);
    }

    @Test
    void removingAnEditorNeverCountsOwners() {
        Membership target = targetWithRole(Role.EDITOR);

        service.remove(caller, "acme", targetId);

        verify(memberships).delete(target);
        verify(memberships, never()).countByIdOrganizationIdAndRole(any(), any());
    }

    @Test
    void aCallerWhoIsNotAnOwnerIsStoppedBeforeTheLock() {
        when(accessPolicy.requireRole(caller, "acme", Role.OWNER)).thenThrow(new ForbiddenException("no"));

        assertThatThrownBy(() -> service.remove(caller, "acme", targetId)).isInstanceOf(ForbiddenException.class);
        verifyNoInteractions(organizations);
    }

    @Test
    void addingAnExistingMemberIsAConflict() {
        when(users.findByEmail("bob@example.com")).thenReturn(Optional.of(bob));
        when(memberships.existsById(new MembershipId(targetId, orgId))).thenReturn(true);

        assertThatThrownBy(() -> service.add(caller, "acme", "Bob@Example.com", Role.EDITOR))
                .isInstanceOfSatisfying(ConflictException.class, e -> assertThat(e.code()).isEqualTo("CONFLICT"));
        verify(memberships, never()).saveAndFlush(any());
    }

    @Test
    void addingAnUnknownEmailIsNotFound() {
        when(users.findByEmail("ghost@example.com")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.add(caller, "acme", "ghost@example.com", Role.EDITOR))
                .isInstanceOf(NotFoundException.class);
    }
}