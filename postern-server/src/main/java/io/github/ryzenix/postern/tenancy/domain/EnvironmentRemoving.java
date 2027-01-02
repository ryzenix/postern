package io.github.ryzenix.postern.tenancy.domain;

import java.util.UUID;

/**
 * Published inside the transaction that removes an environment, just before its row is deleted, so that modules
 * can delete what they keep per environment in an order of their choosing.
 */
public record EnvironmentRemoving(UUID projectId, UUID environmentId) {}