CREATE TABLE registry.sql_strategies (
    id              VARCHAR(100) PRIMARY KEY,
    mode            registry.strategy_mode NOT NULL DEFAULT 'disabled',
    active_version  INTEGER,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    CHECK (mode = 'disabled' OR active_version IS NOT NULL)
);

CREATE TABLE registry.sql_strategy_versions (
    strategy_id  VARCHAR(100) NOT NULL REFERENCES registry.sql_strategies(id),
    version      INTEGER NOT NULL CHECK (version > 0),
    name         VARCHAR(200) NOT NULL,
    description  TEXT,
    dco_keys     TEXT[] NOT NULL DEFAULT '{}',
    checksum     BYTEA NOT NULL,
    created_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (strategy_id, version)
);

ALTER TABLE registry.sql_strategies ADD CONSTRAINT active_strategy_version
    FOREIGN KEY (id, active_version) REFERENCES registry.sql_strategy_versions(strategy_id, version);
