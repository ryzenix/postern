package io.github.ryzenix.postern.audit.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

class AuditEventTest {

    private static final UUID ORG = UUID.randomUUID();
    private static final UUID ACTOR = UUID.randomUUID();
    private static final UUID ENTITY = UUID.randomUUID();

    private static AuditEvent flagEvent(AuditAction action, String before, String after) {
        return new AuditEvent(
                ORG, ACTOR, action, AuditEntityType.FLAG, ENTITY, "web-store", "new-checkout", null, before, after);
    }

    private static AuditEvent configEvent(String environment) {
        return new AuditEvent(
                ORG,
                ACTOR,
                AuditAction.UPDATED,
                AuditEntityType.FLAG_CONFIG,
                ENTITY,
                "web-store",
                "new-checkout",
                environment,
                "{}",
                "{}");
    }

    private static AuditEvent environmentEvent(
            AuditAction action, String flagKey, String environment, String before, String after) {
        return new AuditEvent(
                ORG,
                ACTOR,
                action,
                AuditEntityType.ENVIRONMENT,
                ENTITY,
                "web-store",
                flagKey,
                environment,
                before,
                after);
    }

    @Test
    void aCompleteFlagEventIsAccepted() {
        AuditEvent created = flagEvent(AuditAction.CREATED, null, "{}");
        AuditEvent updated = flagEvent(AuditAction.UPDATED, "{}", "{}");

        assertThat(created.flagKey()).isEqualTo("new-checkout");
        assertThat(updated.environmentKey()).isNull();
    }

    @Test
    void aCompleteConfigEventIsAccepted() {
        assertThat(configEvent("prod").environmentKey()).isEqualTo("prod");
    }

    @Test
    void everyRequiredFieldIsChecked() {
        UUID o = ORG;
        UUID a = ACTOR;
        UUID e = ENTITY;
        AuditAction u = AuditAction.UPDATED;
        AuditEntityType f = AuditEntityType.FLAG;

        assertThatThrownBy(() -> new AuditEvent(null, a, u, f, e, "p", "f", null, "{}", "{}"))
                .hasMessage("organizationId is required");
        assertThatThrownBy(() -> new AuditEvent(o, null, u, f, e, "p", "f", null, "{}", "{}"))
                .hasMessage("actorId is required");
        assertThatThrownBy(() -> new AuditEvent(o, a, null, f, e, "p", "f", null, "{}", "{}"))
                .hasMessage("action is required");
        assertThatThrownBy(() -> new AuditEvent(o, a, u, null, e, "p", "f", null, "{}", "{}"))
                .hasMessage("entityType is required");
        assertThatThrownBy(() -> new AuditEvent(o, a, u, f, null, "p", "f", null, "{}", "{}"))
                .hasMessage("entityId is required");
        assertThatThrownBy(() -> new AuditEvent(o, a, u, f, e, null, "f", null, "{}", "{}"))
                .hasMessage("projectKey is required");
        assertThatThrownBy(() -> new AuditEvent(o, a, u, f, e, "p", null, null, "{}", "{}"))
                .hasMessage("flagKey is required");
    }

    @Test
    void aFlagEventMustNotCarryAnEnvironment() {
        assertThatThrownBy(() -> new AuditEvent(
                        ORG, ACTOR, AuditAction.UPDATED, AuditEntityType.FLAG, ENTITY, "p", "f", "prod", "{}", "{}"))
                .hasMessage("a flag change has no environmentKey");
    }

    @Test
    void aConfigEventNeedsAnEnvironment() {
        assertThatThrownBy(() -> configEvent(null)).hasMessage("a config change needs an environmentKey");
    }

    @Test
    void aCreationHasNoBeforeState() {
        assertThatThrownBy(() -> flagEvent(AuditAction.CREATED, "{}", "{}"))
                .hasMessage("a creation has no before state");
    }

    @Test
    void aCreationNeedsAnAfterState() {
        assertThatThrownBy(() -> flagEvent(AuditAction.CREATED, null, null))
                .hasMessage("a creation needs an after state");
    }

    @ParameterizedTest
    @EnumSource(
            value = AuditAction.class,
            names = {"UPDATED", "TOGGLED", "ARCHIVED"})
    void anyOtherChangeNeedsBothStates(AuditAction action) {
        assertThatThrownBy(() -> flagEvent(action, null, "{}"))
                .hasMessage("a change needs both a before and an after state");
        assertThatThrownBy(() -> flagEvent(action, "{}", null))
                .hasMessage("a change needs both a before and an after state");
    }

    @Test
    void aCompleteEnvironmentEventIsAccepted() {
        AuditEvent created = environmentEvent(AuditAction.CREATED, null, "qa", null, "{}");
        AuditEvent deleted = environmentEvent(AuditAction.DELETED, null, "qa", "{}", null);

        assertThat(created.environmentKey()).isEqualTo("qa");
        assertThat(deleted.afterJson()).isNull();
    }

    @Test
    void anEnvironmentEventHasNoFlagKey() {
        assertThatThrownBy(() -> environmentEvent(AuditAction.CREATED, "new-checkout", "qa", null, "{}"))
                .hasMessage("an environment change has no flagKey");
    }

    @Test
    void anEnvironmentEventNeedsAnEnvironmentKey() {
        assertThatThrownBy(() -> environmentEvent(AuditAction.CREATED, null, null, null, "{}"))
                .hasMessage("an environment change needs an environmentKey");
    }

    @Test
    void aDeletionHasNoAfterState() {
        assertThatThrownBy(() -> environmentEvent(AuditAction.DELETED, null, "qa", "{}", "{}"))
                .hasMessage("a deletion has no after state");
    }

    @Test
    void aDeletionNeedsABeforeState() {
        assertThatThrownBy(() -> environmentEvent(AuditAction.DELETED, null, "qa", null, null))
                .hasMessage("a deletion needs a before state");
    }
}