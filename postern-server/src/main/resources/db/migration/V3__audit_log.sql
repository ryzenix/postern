CREATE TABLE audit_logs (
    id              BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    organization_id UUID        NOT NULL REFERENCES organizations (id) ON DELETE CASCADE,
    actor_id        UUID        REFERENCES users (id) ON DELETE SET NULL,
    action          TEXT        NOT NULL CHECK (action IN ('CREATED', 'UPDATED', 'TOGGLED', 'ARCHIVED')),
    entity_type     TEXT        NOT NULL CHECK (entity_type IN ('FLAG', 'FLAG_CONFIG')),
    entity_id       UUID        NOT NULL,
    project_key     TEXT,
    flag_key        TEXT,
    environment_key TEXT,
    before_state    JSONB,
    after_state     JSONB,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX ix_audit_org_id_desc ON audit_logs (organization_id, id DESC);
CREATE INDEX ix_audit_entity_id_desc ON audit_logs (entity_type, entity_id, id DESC);

-- Audit rows are append-only. The one allowed change is the database itself clearing
-- actor_id when a user is deleted (ON DELETE SET NULL); every other UPDATE is refused.
CREATE FUNCTION audit_logs_refuse_update() RETURNS trigger AS $$
BEGIN
    IF OLD.actor_id IS NOT NULL
       AND NEW.actor_id IS NULL
       AND (to_jsonb(NEW) - 'actor_id') = (to_jsonb(OLD) - 'actor_id') THEN
        RETURN NEW;
    END IF;
    RAISE EXCEPTION 'audit_logs is append-only';
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_audit_logs_refuse_update
    BEFORE UPDATE ON audit_logs
    FOR EACH ROW EXECUTE FUNCTION audit_logs_refuse_update();