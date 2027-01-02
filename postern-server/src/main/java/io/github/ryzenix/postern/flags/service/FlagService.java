
package io.github.ryzenix.postern.flags.service;

import io.github.ryzenix.postern.audit.domain.AuditAction;
import io.github.ryzenix.postern.audit.domain.AuditEntityType;
import io.github.ryzenix.postern.audit.domain.AuditEvent;
import io.github.ryzenix.postern.audit.service.AuditService;
import io.github.ryzenix.postern.flags.domain.FlagChanges;
import io.github.ryzenix.postern.flags.domain.FlagRepository;
import io.github.ryzenix.postern.flags.domain.FlagView;
import io.github.ryzenix.postern.flags.domain.NewFlag;
import io.github.ryzenix.postern.shared.error.ConflictException;
import io.github.ryzenix.postern.shared.error.NotFoundException;
import io.github.ryzenix.postern.tenancy.domain.EnvironmentView;
import io.github.ryzenix.postern.tenancy.domain.ProjectAccess;
import io.github.ryzenix.postern.tenancy.domain.Role;
import io.github.ryzenix.postern.tenancy.service.EnvironmentVersionService;
import io.github.ryzenix.postern.tenancy.service.ProjectLockService;
import io.github.ryzenix.postern.tenancy.service.ProjectService;
import java.util.Map;
import java.util.UUID;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

@Service
public class FlagService {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final ProjectService projects;
    private final FlagRepository flags;
    private final EnvironmentVersionService environmentVersions;
    private final AuditService audit;
    private final ProjectLockService projectLocks;

    public FlagService(
            ProjectService projects,
            FlagRepository flags,
            EnvironmentVersionService environmentVersions,
            AuditService audit,
            ProjectLockService projectLocks) {
        this.projects = projects;
        this.flags = flags;
        this.environmentVersions = environmentVersions;
        this.audit = audit;
        this.projectLocks = projectLocks;
    }

    /**
     * Creates the flag, its variations and one disabled config for every environment of the project, all in
     * one transaction: either the flag exists completely or not at all. The audit row is part of it.
     */
    @Transactional
    public FlagView create(UUID callerId, String orgSlug, String projectKey, NewFlag flag) {
        ProjectAccess access = projects.requireProject(callerId, orgSlug, projectKey, Role.EDITOR);
        UUID projectId = access.project().id();
        
        // Explicit on purpose. Today the foreign key on flags.project_id gives the same protection, but only
        // because the environments are read after the insert. This lock does not depend on statement order.
        projectLocks.lockForFlagCreation(projectId);

        if (flags.existsByKey(projectId, flag.key())) {
            throw keyTaken();
        }

        UUID flagId = UUID.randomUUID();
        try {
            flags.insertFlag(flagId, projectId, flag);
        } catch (DuplicateKeyException e) {
            // Two creations of the same key at the same moment: the unique constraint decides.
            throw keyTaken();
        }

        Map<String, UUID> variationIds = flags.insertVariations(flagId, flag.variations());
        UUID offVariationId = variationIds.get(flag.offVariationKey());
        String fallthrough = JSON.writeValueAsString(Map.of("variation", flag.fallthroughVariationKey()));

        for (EnvironmentView environment : projects.environmentsOf(access)) {
            flags.insertConfig(UUID.randomUUID(), flagId, environment.id(), offVariationId, fallthrough);
        }

        FlagView created = flags.find(projectId, flag.key()).orElseThrow();
        recordFlag(callerId, access, AuditAction.CREATED, null, created);
        environmentVersions.bumpAll(projectId);
        return created;
    }

    @Transactional(readOnly = true)
    public FlagView get(UUID callerId, String orgSlug, String projectKey, String flagKey) {
        ProjectAccess access = projects.requireProject(callerId, orgSlug, projectKey, Role.VIEWER);
        return flags.find(access.project().id(), flagKey).orElseThrow(FlagService::flagNotFound);
    }

    @Transactional(readOnly = true)
    public Page<FlagView> list(
            UUID callerId, String orgSlug, String projectKey, boolean includeArchived, Pageable pageable) {
        ProjectAccess access = projects.requireProject(callerId, orgSlug, projectKey, Role.VIEWER);
        return flags.list(access.project().id(), includeArchived, pageable);
    }

    /**
     * Changes the name and/or description of the version the caller read ({@code ifMatch}). An archived flag
     * is read-only.
     */
    @Transactional
    public FlagView update(
            UUID callerId,
            String orgSlug,
            String projectKey,
            String flagKey,
            String ifMatch,
            FlagChanges changes) {
        ProjectAccess access = projects.requireProject(callerId, orgSlug, projectKey, Role.EDITOR);
        UUID projectId = access.project().id();
        FlagView flag = flags.find(projectId, flagKey).orElseThrow(FlagService::flagNotFound);
        long expected = VersionCheck.require(ifMatch, flag.version());
        if (!flags.updateDetails(flag.id(), expected, changes.name(), changes.description())) {
            throw lostChange(projectId, flagKey, "An archived flag cannot be changed.");
        }
        FlagView updated = flags.find(projectId, flagKey).orElseThrow();
        recordFlag(callerId, access, AuditAction.UPDATED, flag, updated);
        return updated;
    }

    /** Archives the flag the caller read. Its variations and configs stay; the flag just stops being active. */
    @Transactional
    public FlagView archive(UUID callerId, String orgSlug, String projectKey, String flagKey, String ifMatch) {
        ProjectAccess access = projects.requireProject(callerId, orgSlug, projectKey, Role.EDITOR);
        UUID projectId = access.project().id();
        FlagView flag = flags.find(projectId, flagKey).orElseThrow(FlagService::flagNotFound);
        long expected = VersionCheck.require(ifMatch, flag.version());
        if (!flags.archive(flag.id(), expected)) {
            throw lostChange(projectId, flagKey, "The flag is already archived.");
        }
        FlagView archived = flags.find(projectId, flagKey).orElseThrow();
        recordFlag(callerId, access, AuditAction.ARCHIVED, flag, archived);
        environmentVersions.bumpAll(projectId);
        return archived;
    }

    /** One audit row, in the caller's transaction. {@code before} is null for a creation. */
    private void recordFlag(UUID callerId, ProjectAccess access, AuditAction action, FlagView before, FlagView after) {
        audit.record(new AuditEvent(
                access.organization().organizationId(),
                callerId,
                action,
                AuditEntityType.FLAG,
                after.id(),
                access.project().key(),
                after.key(),
                null,
                before == null ? null : AuditSnapshots.flag(before),
                AuditSnapshots.flag(after)));
    }

    /**
     * The write changed nothing although the version matched a moment ago, so the flag was archived or
     * changed by someone else in between. The database decided, so this is the answer to a real race.
     */
    private ConflictException lostChange(UUID projectId, String flagKey, String archivedMessage) {
        FlagView now = flags.find(projectId, flagKey).orElseThrow(FlagService::flagNotFound);
        if (now.archivedAt() != null) {
            return new ConflictException("FLAG_ARCHIVED", archivedMessage);
        }
        return new ConflictException(
                "CONFLICT", "The flag was changed by someone else at the same moment. Fetch it again and retry.");
    }

    static NotFoundException flagNotFound() {
        return new NotFoundException("Flag not found.");
    }

    private static ConflictException keyTaken() {
        return new ConflictException("KEY_TAKEN", "A flag with this key already exists in the project.");
    }
}
