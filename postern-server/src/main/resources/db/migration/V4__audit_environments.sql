-- Environment changes are audited too: a new entity type, and a new action for removing one.
ALTER TABLE audit_logs DROP CONSTRAINT IF EXISTS audit_logs_action_check;
ALTER TABLE audit_logs DROP CONSTRAINT IF EXISTS audit_logs_entity_type_check;
ALTER TABLE audit_logs
    ADD CONSTRAINT audit_logs_action_check
        CHECK (action IN ('CREATED', 'UPDATED', 'TOGGLED', 'ARCHIVED', 'DELETED'));
ALTER TABLE audit_logs
    ADD CONSTRAINT audit_logs_entity_type_check
        CHECK (entity_type IN ('FLAG', 'FLAG_CONFIG', 'ENVIRONMENT'));