CREATE UNLOGGED TABLE strategy_runtime.strategy_context (
    id                      UUID NOT NULL,
    amount                  NUMERIC,
    interface_type          TEXT,
    channel                 TEXT,
    sub_channel             TEXT,
    platform                TEXT,
    sso_id                  TEXT,
    point_id                TEXT,
    product_types           TEXT[] NOT NULL,
    allow_client_commission BOOLEAN,
    dco_results             JSONB,
    additional_fields       JSONB,
    partner                 JSONB,
    created_at              TIMESTAMPTZ NOT NULL DEFAULT statement_timestamp(),
    workspace               XID8 NOT NULL DEFAULT pg_current_xact_id(),
    PRIMARY KEY (workspace, id)
);
