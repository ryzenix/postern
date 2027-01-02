package io.github.ryzenix.postern.tenancy.domain;

import java.util.UUID;

/**
 * Published inside the transaction that adds an environment to a project. Modules that keep data per
 * environment (today: flag configs) listen and give the new environment what it needs, so that tenancy does not
 * have to know about them. The template is the project's oldest environment, to copy defaults from.
 */
public record EnvironmentCreated(UUID projectId, UUID environmentId, UUID templateEnvironmentId) {}