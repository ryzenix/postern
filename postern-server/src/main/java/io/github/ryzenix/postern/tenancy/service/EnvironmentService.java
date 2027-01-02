
package io.github.ryzenix.postern.tenancy.service;

import io.github.ryzenix.postern.shared.error.ConflictException;
import io.github.ryzenix.postern.shared.error.NotFoundException;
import io.github.ryzenix.postern.tenancy.domain.Environment;
import io.github.ryzenix.postern.tenancy.domain.EnvironmentCreated;
import io.github.ryzenix.postern.tenancy.domain.EnvironmentRemoving;
import io.github.ryzenix.postern.tenancy.domain.EnvironmentRepository;
import io.github.ryzenix.postern.tenancy.domain.EnvironmentView;
import io.github.ryzenix.postern.tenancy.domain.ProjectAccess;
import io.github.ryzenix.postern.tenancy.domain.Role;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Adds environments to a project and removes them again. Only an OWNER may do either. */
@Service
public class EnvironmentService {

    /** A new environment gets a config for every flag, so the number of environments is capped. */
    static final int MAX_ENVIRONMENTS = 10;

    private final ProjectService projects;
    private final EnvironmentRepository environments;
    private final ApplicationEventPublisher events;
    private final ProjectLockService projectLocks;

    public EnvironmentService(
            ProjectService projects,
            EnvironmentRepository environments,
            ApplicationEventPublisher events,
            ProjectLockService projectLocks) {
        this.projects = projects;
        this.environments = environments;
        this.events = events;
        this.projectLocks = projectLocks;
    }

    @Transactional
    public EnvironmentView create(UUID callerId, String orgSlug, String projectKey, String key, String name) {
        ProjectAccess access = projects.requireProject(callerId, orgSlug, projectKey, Role.OWNER);
        UUID projectId = access.project().id();

        projectLocks.lockForEnvironmentChange(projectId);

        List<Environment> existing =
                environments.findByProjectIdOrderByCreatedAtAscEnvironmentKeyAsc(projectId);

        if (existing.stream().anyMatch(e -> e.getEnvironmentKey().equals(key))) {
            throw keyTaken();
        }

        if (existing.size() >= MAX_ENVIRONMENTS) {
            throw new ConflictException(
                    "ENVIRONMENT_LIMIT", "A project can have at most " + MAX_ENVIRONMENTS + " environments.");
        }

        Environment created = new Environment(UUID.randomUUID(), projectId, key, name.trim(), 0, Instant.now());

        try {
            environments.saveAndFlush(created);
        } catch (DataIntegrityViolationException e) {
            // Two creations of the same key at the same moment: the unique constraint decides.
            throw keyTaken();
        }

        EnvironmentView createdView = view(created);
        // The oldest environment is the template for the defaults of the new configs.
        events.publishEvent(new EnvironmentCreated(
                access.organization().organizationId(),
                callerId,
                projectId,
                access.project().key(),
                createdView,
                existing.get(0).getId()));
        return createdView;
    }

    @Transactional
    public void delete(UUID callerId, String orgSlug, String projectKey, String environmentKey) {
        ProjectAccess access = projects.requireProject(callerId, orgSlug, projectKey, Role.OWNER);
        UUID projectId = access.project().id();

        projectLocks.lockForEnvironmentChange(projectId);

        List<Environment> existing =
                environments.findByProjectIdOrderByCreatedAtAscEnvironmentKeyAsc(projectId);

        Environment target = existing.stream()
                .filter(e -> e.getEnvironmentKey().equals(environmentKey))
                .findFirst()
                .orElseThrow(() -> new NotFoundException("Environment not found."));

        if (existing.size() == 1) {
            throw new ConflictException("LAST_ENVIRONMENT", "A project needs at least one environment.");
        }

        // The listeners delete the configs first; the SDK keys of the environment go with its row.
        events.publishEvent(new EnvironmentRemoving(
            access.organization().organizationId(), callerId, projectId, access.project().key(), view(target)));
        environments.delete(target);
        environments.flush();
    }

    private static EnvironmentView view(Environment e) {
        return new EnvironmentView(
                e.getId(), e.getEnvironmentKey(), e.getName(), e.getConfigVersion(), e.getCreatedAt());
    }

    private static ConflictException keyTaken() {
        return new ConflictException("KEY_TAKEN", "An environment with this key already exists in the project.");
    }
}
