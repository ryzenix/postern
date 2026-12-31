package io.github.ryzenix.postern.flags.service;

import io.github.ryzenix.postern.audit.domain.AuditPage;
import io.github.ryzenix.postern.audit.domain.AuditQuery;
import io.github.ryzenix.postern.audit.service.AuditService;
import io.github.ryzenix.postern.flags.domain.FlagRepository;
import io.github.ryzenix.postern.tenancy.domain.ProjectAccess;
import io.github.ryzenix.postern.tenancy.domain.Role;
import io.github.ryzenix.postern.tenancy.service.ProjectService;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The change history of one flag: its own changes and the changes of its configs, newest first. */
@Service
public class FlagHistoryService {

    private final ProjectService projects;
    private final FlagRepository flags;
    private final AuditService audit;

    public FlagHistoryService(ProjectService projects, FlagRepository flags, AuditService audit) {
        this.projects = projects;
        this.flags = flags;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public AuditPage history(
            UUID callerId, String orgSlug, String projectKey, String flagKey, Long beforeId, int limit) {
        ProjectAccess access = projects.requireProject(callerId, orgSlug, projectKey, Role.VIEWER);
        flags.find(access.project().id(), flagKey).orElseThrow(FlagService::flagNotFound);
        return audit.page(new AuditQuery(
                access.organization().organizationId(), access.project().key(), flagKey, null, beforeId, limit));
    }
}