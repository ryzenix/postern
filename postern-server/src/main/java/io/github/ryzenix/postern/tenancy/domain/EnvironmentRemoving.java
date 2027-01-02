package io.github.ryzenix.postern.tenancy.domain;

import java.util.UUID;

/**
 * Published inside the transaction that removes an environment, just before its row is deleted, with the
 * environment as it was. Listeners can delete what they keep per environment and record what is going away.
 */
public record EnvironmentRemoving(
        UUID organizationId, UUID actorId, UUID projectId, String projectKey, EnvironmentView environment) {}