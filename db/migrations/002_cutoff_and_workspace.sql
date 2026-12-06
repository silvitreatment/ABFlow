BEGIN;

CREATE FUNCTION partner_settings.lookup_cutoff(product TEXT, request_interface TEXT, request_channel TEXT, request_point UUID)
RETURNS TABLE (configured_cutoff INTEGER, default_cutoff INTEGER)
LANGUAGE sql STABLE SECURITY DEFINER SET search_path = pg_catalog, partner_settings, pg_temp AS $$
    SELECT
        (SELECT cutoff_npv FROM cutoff_npv_settings
         WHERE product_type = CASE
             WHEN pg_input_is_valid(product, 'partner_settings.cutoff_product_type')
             THEN product::partner_settings.cutoff_product_type
         END
           AND (interface IS NULL OR interface::TEXT = request_interface)
           AND (channel IS NULL OR channel::TEXT = request_channel)
           AND (point_id IS NULL OR point_id = request_point)
         ORDER BY (interface IS NOT NULL) DESC, (channel IS NOT NULL) DESC, (point_id IS NOT NULL) DESC
         LIMIT 1),
        (SELECT cutoff_npv FROM cutoff_npv_default WHERE singleton);
$$;
REVOKE ALL ON FUNCTION partner_settings.lookup_cutoff(TEXT, TEXT, TEXT, UUID) FROM PUBLIC;
GRANT USAGE ON SCHEMA partner_settings TO abflow_registry;
GRANT EXECUTE ON FUNCTION partner_settings.lookup_cutoff(TEXT, TEXT, TEXT, UUID) TO abflow_registry;

CREATE OR REPLACE FUNCTION partner_settings.resolve_cutoff(
    product TEXT, request_interface TEXT, request_channel TEXT, request_point UUID, incoming_cutoff NUMERIC
)
RETURNS NUMERIC LANGUAGE sql STABLE SECURITY DEFINER SET search_path = pg_catalog, partner_settings, pg_temp AS $$
    SELECT COALESCE(configured_cutoff, incoming_cutoff, default_cutoff)
    FROM partner_settings.lookup_cutoff(product, request_interface, request_channel, request_point);
$$;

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

CREATE UNLOGGED TABLE strategy_runtime.strategy_offer (
    id                        UUID NOT NULL,
    offer_id                  TEXT NOT NULL,
    product_type              TEXT NOT NULL,
    offer_pid                 TEXT,
    fin_institute             TEXT,
    tariff_settings           JSONB,
    max_term                  INT,
    max_term_type             TEXT,
    application_id            TEXT,
    client_commission_percent NUMERIC,
    npv                       NUMERIC,
    cutoff_npv                NUMERIC,
    status                    TEXT,
    reject_reason             TEXT,
    order_position            INT,
    dco_results               JSONB,
    created_at                TIMESTAMPTZ NOT NULL DEFAULT statement_timestamp(),
    first_payment_percent     INTEGER,
    partner_crm_id            TEXT,
    interface_type            TEXT,
    workspace                 XID8 NOT NULL DEFAULT pg_current_xact_id(),
    PRIMARY KEY (workspace, id, offer_id)
);

CREATE INDEX ON strategy_runtime.strategy_context (created_at);
CREATE INDEX ON strategy_runtime.strategy_offer (created_at);

ALTER TABLE strategy_runtime.strategy_context ENABLE ROW LEVEL SECURITY;
ALTER TABLE strategy_runtime.strategy_offer ENABLE ROW LEVEL SECURITY;

-- Bind access to the database transaction identity, independent of caller-supplied RequestId or settings.
CREATE POLICY request_workspace ON strategy_runtime.strategy_context
    USING (workspace = (SELECT pg_current_xact_id_if_assigned()))
    WITH CHECK (workspace = pg_current_xact_id());
CREATE POLICY request_workspace ON strategy_runtime.strategy_offer
    USING (workspace = (SELECT pg_current_xact_id_if_assigned()))
    WITH CHECK (workspace = pg_current_xact_id());

GRANT SELECT, INSERT ON strategy_runtime.strategy_context, strategy_runtime.strategy_offer TO abflow_runtime;
GRANT UPDATE (status, order_position, reject_reason) ON strategy_runtime.strategy_offer TO abflow_runtime;

CREATE VIEW strategy_runtime.context WITH (security_invoker = true) AS
    SELECT id, amount, interface_type, channel, sub_channel, platform, sso_id, point_id,
           product_types, allow_client_commission, dco_results, additional_fields, partner, created_at
    FROM strategy_runtime.strategy_context;

CREATE VIEW strategy_runtime.offers WITH (security_invoker = true) AS
    SELECT o.id, o.offer_id, o.product_type, o.offer_pid, o.fin_institute, o.tariff_settings, o.max_term, o.max_term_type,
           o.application_id, o.client_commission_percent, o.npv, o.cutoff_npv, o.status, o.reject_reason, o.order_position,
           o.dco_results, o.created_at, o.first_payment_percent, o.partner_crm_id, o.interface_type
    FROM strategy_runtime.strategy_offer o
    JOIN strategy_runtime.strategy_context c USING (workspace, id);

GRANT SELECT ON strategy_runtime.context, strategy_runtime.offers TO abflow_runtime;
ALTER FUNCTION strategy_runtime.run_script(TEXT, INTEGER) SET search_path = pg_catalog, strategy_runtime, pg_temp;

-- Support validators which still call prepare_request before setting a pg_temp-only search path.
CREATE OR REPLACE FUNCTION strategy_runtime.prepare_request(request_id UUID) RETURNS void
LANGUAGE plpgsql SET search_path = pg_catalog, pg_temp AS $$
BEGIN
    CREATE TEMP TABLE request_scope (id UUID PRIMARY KEY) ON COMMIT DROP;
    INSERT INTO pg_temp.request_scope VALUES (request_id);

    CREATE TEMP VIEW context AS
        SELECT c.* FROM strategy_runtime.context c JOIN pg_temp.request_scope r USING (id);

    CREATE TEMP VIEW offers AS
        SELECT o.* FROM strategy_runtime.offers o JOIN pg_temp.request_scope r USING (id);
END;
$$;

CREATE FUNCTION strategy_runtime.purge_expired_requests(retention_seconds INTEGER, batch_size INTEGER)
RETURNS TABLE (offers_deleted BIGINT, contexts_deleted BIGINT)
LANGUAGE sql VOLATILE SECURITY DEFINER SET search_path = pg_catalog, strategy_runtime, pg_temp AS $$
    WITH expired_offers AS (
        SELECT workspace, id, offer_id
        FROM strategy_offer
        WHERE created_at < statement_timestamp() - make_interval(secs => greatest(1, retention_seconds))
        ORDER BY created_at
        LIMIT greatest(1, least(batch_size, 10000))
        FOR UPDATE SKIP LOCKED
    ),
    deleted_offers AS (
        DELETE FROM strategy_offer o USING expired_offers e
        WHERE (o.workspace, o.id, o.offer_id) = (e.workspace, e.id, e.offer_id)
        RETURNING 1
    ),
    expired_contexts AS (
        SELECT workspace, id
        FROM strategy_context
        WHERE created_at < statement_timestamp() - make_interval(secs => greatest(1, retention_seconds))
        ORDER BY created_at
        LIMIT greatest(1, least(batch_size, 10000))
        FOR UPDATE SKIP LOCKED
    ),
    deleted_contexts AS (
        DELETE FROM strategy_context c USING expired_contexts e
        WHERE (c.workspace, c.id) = (e.workspace, e.id)
        RETURNING 1
    )
    SELECT (SELECT count(*) FROM deleted_offers), (SELECT count(*) FROM deleted_contexts);
$$;
REVOKE ALL ON FUNCTION strategy_runtime.purge_expired_requests(INTEGER, INTEGER) FROM PUBLIC;
GRANT USAGE ON SCHEMA strategy_runtime TO abflow_registry;
GRANT EXECUTE ON FUNCTION strategy_runtime.purge_expired_requests(INTEGER, INTEGER) TO abflow_registry;

COMMIT;
