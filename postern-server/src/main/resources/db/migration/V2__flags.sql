CREATE TABLE flags (
    id          UUID PRIMARY KEY,
    project_id  UUID        NOT NULL REFERENCES projects (id) ON DELETE CASCADE,
    key         TEXT        NOT NULL CHECK (key ~ '^[a-z0-9][a-z0-9_-]{1,62}$'),
    name        TEXT        NOT NULL,
    description TEXT        NOT NULL DEFAULT '',
    type        TEXT        NOT NULL CHECK (type IN ('BOOLEAN', 'STRING', 'NUMBER', 'JSON')),
    archived_at TIMESTAMPTZ,
    version     BIGINT      NOT NULL DEFAULT 1,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (project_id, key)
);

CREATE TABLE variations (
    id         UUID PRIMARY KEY,
    flag_id    UUID        NOT NULL REFERENCES flags (id) ON DELETE CASCADE,
    key        TEXT        NOT NULL CHECK (key ~ '^[a-z0-9][a-z0-9_-]{0,62}$'),
    position   INTEGER     NOT NULL CHECK (position >= 0),
    name       TEXT        NOT NULL,
    value      JSONB       NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (flag_id, key),
    UNIQUE (flag_id, position),
    UNIQUE (id, flag_id)
);

CREATE TABLE flag_configs (
    id               UUID PRIMARY KEY,
    flag_id          UUID        NOT NULL REFERENCES flags (id) ON DELETE CASCADE,
    environment_id   UUID        NOT NULL REFERENCES environments (id) ON DELETE CASCADE,
    enabled          BOOLEAN     NOT NULL DEFAULT false,
    off_variation_id UUID        NOT NULL,
    rules            JSONB       NOT NULL DEFAULT '[]'::jsonb CHECK (jsonb_typeof(rules) = 'array'),
    fallthrough      JSONB       NOT NULL CHECK (jsonb_typeof(fallthrough) = 'object'),
    version          BIGINT      NOT NULL DEFAULT 1,
    created_at       TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at       TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (flag_id, environment_id),
    FOREIGN KEY (off_variation_id, flag_id) REFERENCES variations (id, flag_id)
);
CREATE INDEX ix_flag_configs_environment ON flag_configs (environment_id);