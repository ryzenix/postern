package io.github.ryzenix.postern.tenancy.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.ryzenix.postern.shared.error.ForbiddenException;
import io.github.ryzenix.postern.shared.error.NotFoundException;
import io.github.ryzenix.postern.tenancy.domain.MembershipRepository;
import io.github.ryzenix.postern.tenancy.domain.OrganizationAccess;
import io.github.ryzenix.postern.tenancy.domain.Role;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class AccessPolicyTest {

    private final MembershipRepository memberships = mock(MembershipRepository.class);
    private final AccessPolicy policy = new AccessPolicy(memberships);
    private final UUID userId = UUID.randomUUID();

    private static OrganizationAccess access(Role role) {
        return new OrganizationAccess(UUID.randomUUID(), "acme", "Acme", Instant.now(), role);
    }

    @Test
    void aNonMemberOrAnUnknownOrganizationIsNotFound() {
        when(memberships.findAccess(userId, "acme")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> policy.requireRole(userId, "acme", Role.VIEWER))
                .isInstanceOf(NotFoundException.class)
                .hasMessage("Organization not found.");
    }

    @Test
    void aMemberWithTooLowARoleIsForbidden() {
        when(memberships.findAccess(userId, "acme")).thenReturn(Optional.of(access(Role.VIEWER)));

        assertThatThrownBy(() -> policy.requireRole(userId, "acme", Role.EDITOR))
                .isInstanceOf(ForbiddenException.class);
    }

    @Test
    void aMemberWithEnoughRoleGetsTheAccess() {
        OrganizationAccess editor = access(Role.EDITOR);
        when(memberships.findAccess(userId, "acme")).thenReturn(Optional.of(editor));

        assertThat(policy.requireRole(userId, "acme", Role.EDITOR)).isEqualTo(editor);
    }
}