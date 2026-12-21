package io.github.ryzenix.postern.tenancy.web;

import io.github.ryzenix.postern.tenancy.domain.OrganizationAccess;
import io.github.ryzenix.postern.tenancy.domain.Role;
import java.time.Instant;

public record OrganizationResponse(String slug, String name, Role role, Instant createdAt) {

    static OrganizationResponse from(OrganizationAccess access) {
        return new OrganizationResponse(access.slug(), access.name(), access.role(), access.createdAt());
    }
}