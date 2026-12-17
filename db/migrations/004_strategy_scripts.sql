CREATE TABLE registry.sql_strategy_scripts (
    id              BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    strategy_id     VARCHAR(100) NOT NULL,
    version         INTEGER NOT NULL,
    script_type     registry.script_type NOT NULL,
    script_file     VARCHAR(200) NOT NULL,
    script_sql      TEXT NOT NULL CHECK (btrim(script_sql) <> ''),
    description     TEXT,
    dco             JSONB,
    execution_order INTEGER NOT NULL DEFAULT 0 CHECK (execution_order >= 0),
    enabled         BOOLEAN NOT NULL DEFAULT true,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    FOREIGN KEY (strategy_id, version) REFERENCES registry.sql_strategy_versions(strategy_id, version),
    UNIQUE (strategy_id, version, script_file),
    CHECK (dco IS NULL OR jsonb_typeof(dco) = 'array')
);
