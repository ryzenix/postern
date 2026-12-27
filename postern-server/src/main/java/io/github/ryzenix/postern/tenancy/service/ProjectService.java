package io.github.ryzenix.postern.tenancy.service;

import io.github.ryzenix.postern.shared.error.ConflictException;
import io.github.ryzenix.postern.shared.error.NotFoundException;
import io.github.ryzenix.postern.tenancy.domain.Environment;
import io.github.ryzenix.postern.tenancy.domain.EnvironmentRepository;
import io.github.ryzenix.postern.tenancy.domain.EnvironmentView;
import io.github.ryzenix.postern.tenancy.domain.OrganizationAccess;
import io.github.ryzenix.postern.tenancy.domain.Project;
import io.github.ryzenix.postern.tenancy.domain.ProjectAccess;
import io.github.ryzenix.postern.tenancy.domain.ProjectRepository;
import io.github.ryzenix.postern.tenancy.domain.ProjectView;
import io.github.ryzenix.postern.tenancy.domain.Role;
import io.github.ryzenix.postern.tenancy.domain.EnvironmentAccess;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;


@Service
public class ProjectService {

    private record DefaultEnvironment(String key, String name) {}

    private static final List<DefaultEnvironment> DEFAULT_ENVIRONMENTS = List.of(
            new DefaultEnvironment("dev", "Development"),
            new DefaultEnvironment("staging", "Staging"),
            new DefaultEnvironment("prod", "Production"));

    private final AccessPolicy accessPolicy;
    private final ProjectRepository projects;
    private final EnvironmentRepository environments;

    public ProjectService(AccessPolicy accessPolicy, ProjectRepository projects, EnvironmentRepository environments) {
        this.accessPolicy = accessPolicy;
        this.projects = projects;
        this.environments = environments;
    }

    /** Creates the project and its dev, staging and prod environments in one transaction. */
    @Transactional
    public ProjectView create(UUID callerId, String orgSlug, String key, String name) {
        OrganizationAccess organization = accessPolicy.requireRole(callerId, orgSlug, Role.EDITOR);
        if (projects.existsByOrganizationIdAndProjectKey(organization.organizationId(), key)) {
            throw keyTaken();
        }
        Instant now = Instant.now();
        Project project = new Project(UUID.randomUUID(), organization.organizationId(), key, name.trim(), now);
        try {
            projects.saveAndFlush(project);
        } catch (DataIntegrityViolationException e) {
            // Two creations of the same key at the same moment: the unique constraint decides.
            throw keyTaken();
        }
        // Stamped one millisecond apart so they always list in the order dev, staging, prod.
        for (int i = 0; i < DEFAULT_ENVIRONMENTS.size(); i++) {
            DefaultEnvironment defaults = DEFAULT_ENVIRONMENTS.get(i);
            environments.save(new Environment(
                    UUID.randomUUID(), project.getId(), defaults.key(), defaults.name(), 0, now.plusMillis(i)));
        }
        environments.flush();
        return view(project);
    }

    @Transactional(readOnly = true)
    public Page<ProjectView> list(UUID callerId, String orgSlug, Pageable pageable) {
        OrganizationAccess organization = accessPolicy.requireRole(callerId, orgSlug, Role.VIEWER);
        return projects.findByOrganizationIdOrderByProjectKey(organization.organizationId(), pageable)
                .map(ProjectService::view);
    }

    /**
     * The one way to reach a project: the caller's role in the organization is checked first, and the
     * project is looked up inside that organization only. An unknown key is a 404.
     */
    @Transactional(readOnly = true)
    public ProjectAccess requireProject(UUID callerId, String orgSlug, String projectKey, Role minimumRole) {
        OrganizationAccess organization = accessPolicy.requireRole(callerId, orgSlug, minimumRole);
        Project project = projects.findByOrganizationIdAndProjectKey(organization.organizationId(), projectKey)
                .orElseThrow(() -> new NotFoundException("Project not found."));
        return new ProjectAccess(organization, view(project));
    }

    @Transactional(readOnly = true)
    public List<EnvironmentView> listEnvironments(UUID callerId, String orgSlug, String projectKey) {
        return environmentsOf(requireProject(callerId, orgSlug, projectKey, Role.VIEWER));
    }

    /** The environments of a project the caller has already been given access to. */
    @Transactional(readOnly = true)
    public List<EnvironmentView> environmentsOf(ProjectAccess access) {
        return environments.findByProjectIdOrderByCreatedAtAscEnvironmentKeyAsc(access.project().id()).stream()
                .map(e -> new EnvironmentView(
                        e.getId(), e.getEnvironmentKey(), e.getName(), e.getConfigVersion(), e.getCreatedAt()))
                .toList();
    }

    /** Role check, then the project inside that organization, then the environment inside that project. */
    @Transactional(readOnly = true)
    public EnvironmentAccess requireEnvironment(
            UUID callerId, String orgSlug, String projectKey, String environmentKey, Role minimumRole) {
        ProjectAccess project = requireProject(callerId, orgSlug, projectKey, minimumRole);
        Environment environment = environments
                .findByProjectIdAndEnvironmentKey(project.project().id(), environmentKey)
                .orElseThrow(() -> new NotFoundException("Environment not found."));
        return new EnvironmentAccess(
                project,
                new EnvironmentView(
                        environment.getId(),
                        environment.getEnvironmentKey(),
                        environment.getName(),
                        environment.getConfigVersion(),
                        environment.getCreatedAt()));
    }

    private static ProjectView view(Project project) {
        return new ProjectView(project.getId(), project.getProjectKey(), project.getName(), project.getCreatedAt());
    }

    private static ConflictException keyTaken() {
        return new ConflictException("KEY_TAKEN", "A project with this key already exists in the organization.");
    }
}