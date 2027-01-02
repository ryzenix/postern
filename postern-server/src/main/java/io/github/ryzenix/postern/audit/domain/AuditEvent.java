package io.github.ryzenix.postern.audit.domain;

import java.util.UUID;

/**
 * One change to record. The before and after states are JSON text built by the module that owns the entity,
 * so the audit module never needs to know what a flag looks like.
 *
 * <p>The database only needs an organization, an action, a type and an entity id. This record asks for more,
 * so every row can be found by project, flag and environment, and every change says what it was and what it
 * became.
 */
public record AuditEvent(
        UUID organizationId,
        UUID actorId,
        AuditAction action,
        AuditEntityType entityType,
        UUID entityId,
        String projectKey,
        String flagKey,
        String environmentKey,
        String beforeJson,
        String afterJson) {

        public AuditEvent {
        require(organizationId != null, "organizationId is required");
        require(actorId != null, "actorId is required");
        require(action != null, "action is required");
        require(entityType != null, "entityType is required");
        require(entityId != null, "entityId is required");
        require(projectKey != null, "projectKey is required");
        switch (entityType) {
            case FLAG -> {
                require(flagKey != null, "flagKey is required");
                require(environmentKey == null, "a flag change has no environmentKey");
            }
            case FLAG_CONFIG -> {
                require(flagKey != null, "flagKey is required");
                require(environmentKey != null, "a config change needs an environmentKey");
            }
            case ENVIRONMENT -> {
                require(flagKey == null, "an environment change has no flagKey");
                require(environmentKey != null, "an environment change needs an environmentKey");
            }
        }
        if (action == AuditAction.CREATED) {
            require(beforeJson == null, "a creation has no before state");
            require(afterJson != null, "a creation needs an after state");
        } else if (action == AuditAction.DELETED) {
            require(beforeJson != null, "a deletion needs a before state");
            require(afterJson == null, "a deletion has no after state");
        } else {
            require(beforeJson != null && afterJson != null, "a change needs both a before and an after state");
        }
    }

    private static void require(boolean ok, String message) {
        if (!ok) {
            throw new IllegalArgumentException(message);
        }
    }
}