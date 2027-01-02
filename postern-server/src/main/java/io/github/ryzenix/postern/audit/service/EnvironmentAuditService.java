package io.github.ryzenix.postern.audit.service;

import io.github.ryzenix.postern.audit.domain.AuditAction;
import io.github.ryzenix.postern.audit.domain.AuditEntityType;
import io.github.ryzenix.postern.audit.domain.AuditEvent;
import io.github.ryzenix.postern.tenancy.domain.EnvironmentCreated;
import io.github.ryzenix.postern.tenancy.domain.EnvironmentRemoving;
import io.github.ryzenix.postern.tenancy.domain.EnvironmentView;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * Records environment changes. Tenancy announces them with an event, so tenancy and audit do not depend on
 * each other. The listeners run in the transaction of the change and refuse to run without one: if the row
 * cannot be written, the change is undone.
 */
@Service
public class EnvironmentAuditService {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final AuditService audit;

    public EnvironmentAuditService(AuditService audit) {
        this.audit = audit;
    }

    @EventListener
    @Transactional(propagation = Propagation.MANDATORY)
    public void onCreated(EnvironmentCreated event) {
        audit.record(new AuditEvent(
                event.organizationId(),
                event.actorId(),
                AuditAction.CREATED,
                AuditEntityType.ENVIRONMENT,
                event.environment().id(),
                event.projectKey(),
                null,
                event.environment().key(),
                null,
                snapshot(event.environment())));
    }

    @EventListener
    @Transactional(propagation = Propagation.MANDATORY)
    public void onRemoving(EnvironmentRemoving event) {
        audit.record(new AuditEvent(
                event.organizationId(),
                event.actorId(),
                AuditAction.DELETED,
                AuditEntityType.ENVIRONMENT,
                event.environment().id(),
                event.projectKey(),
                null,
                event.environment().key(),
                snapshot(event.environment()),
                null));
    }

    private static String snapshot(EnvironmentView environment) {
        ObjectNode node = JSON.createObjectNode();
        node.put("key", environment.key());
        node.put("name", environment.name());
        node.put("configVersion", environment.configVersion());
        node.put("createdAt", environment.createdAt().toString());
        return node.toString();
    }
}