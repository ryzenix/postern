package io.github.ryzenix.postern.tenancy.web;

import io.github.ryzenix.postern.tenancy.domain.MemberView;
import io.github.ryzenix.postern.tenancy.domain.Role;
import java.time.Instant;
import java.util.UUID;

public record MemberResponse(UUID userId, String email, String displayName, Role role, Instant joinedAt) {

    static MemberResponse from(MemberView view) {
        return new MemberResponse(view.userId(), view.email(), view.displayName(), view.role(), view.joinedAt());
    }
}