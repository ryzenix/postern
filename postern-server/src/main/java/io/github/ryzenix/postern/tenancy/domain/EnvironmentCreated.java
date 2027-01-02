package io.github.ryzenix.postern.tenancy.domain;

import java.util.UUID;

/**
 * Published inside the transaction that adds an environment to a project. Modules that keep data per
 * environment (flag configs) or that record changes (the audit log) listen, so tenancy does not have to know
 * about them. The template is the project's oldest environment, to copy defaults from.
 */
public record EnvironmentCreated(
        UUID organizationId,
        UUID actorId,
        UUID projectId,
        String projectKey,
        EnvironmentView environment,
        UUID templateEnvironmentId) {}