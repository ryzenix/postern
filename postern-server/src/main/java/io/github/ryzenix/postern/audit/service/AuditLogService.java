package io.github.ryzenix.postern.audit.service;

import io.github.ryzenix.postern.audit.domain.AuditEntityType;
import io.github.ryzenix.postern.audit.domain.AuditPage;
import io.github.ryzenix.postern.audit.domain.AuditQuery;
import io.github.ryzenix.postern.tenancy.domain.OrganizationAccess;
import io.github.ryzenix.postern.tenancy.domain.Role;
import io.github.ryzenix.postern.tenancy.service.AccessPolicy;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The audit log of a whole organization. Only an OWNER may read it. */
@Service
public class AuditLogService {

    private final AccessPolicy accessPolicy;
    private final AuditService audit;

    public AuditLogService(AccessPolicy accessPolicy, AuditService audit) {
        this.accessPolicy = accessPolicy;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public AuditPage list(
            UUID callerId,
            String orgSlug,
            String projectKey,
            AuditEntityType entityType,
            Long beforeId,
            int limit) {
        OrganizationAccess organization = accessPolicy.requireRole(callerId, orgSlug, Role.OWNER);
        return audit.page(
                new AuditQuery(organization.organizationId(), projectKey, null, entityType, beforeId, limit));
    }
}