package io.github.ryzenix.postern.identity.web;

import io.github.ryzenix.postern.identity.domain.User;
import io.github.ryzenix.postern.tenancy.domain.OrganizationAccess;
import io.github.ryzenix.postern.tenancy.domain.Role;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record MeResponse(
        UUID id, String email, String displayName, Instant createdAt, List<MembershipResponse> memberships) {

    static MeResponse from(User user, List<OrganizationAccess> organizations) {
        return new MeResponse(
                user.getId(),
                user.getEmail(),
                user.getDisplayName(),
                user.getCreatedAt(),
                organizations.stream()
                        .map(o -> new MembershipResponse(o.slug(), o.name(), o.role()))
                        .toList());
    }

    public record MembershipResponse(String slug, String name, Role role) {}
}