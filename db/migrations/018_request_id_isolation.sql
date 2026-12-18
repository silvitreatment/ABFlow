-- The service rolls back request rows after each run. Clear any rows left by older versions.
TRUNCATE strategy_runtime.strategy_offer, strategy_runtime.strategy_context;

CREATE OR REPLACE VIEW strategy_runtime.offers WITH (security_invoker = true) AS
    SELECT o.id, o.offer_id, o.product_type, o.offer_pid, o.fin_institute, o.tariff_settings, o.max_term, o.max_term_type,
           o.application_id, o.client_commission_percent, o.npv, o.cutoff_npv, o.status, o.reject_reason, o.order_position,
           o.dco_results, o.created_at, o.first_payment_percent, o.partner_crm_id, o.interface_type
    FROM strategy_runtime.strategy_offer o
    JOIN strategy_runtime.strategy_context c USING (id);

DROP POLICY request_workspace ON strategy_runtime.strategy_context;
DROP POLICY request_workspace ON strategy_runtime.strategy_offer;

ALTER TABLE strategy_runtime.strategy_context
    DROP CONSTRAINT strategy_context_pkey,
    DROP COLUMN workspace,
    ADD PRIMARY KEY (id);

ALTER TABLE strategy_runtime.strategy_offer
    DROP CONSTRAINT strategy_offer_pkey,
    DROP COLUMN workspace,
    ADD PRIMARY KEY (id, offer_id);

CREATE POLICY request_scope ON strategy_runtime.strategy_context
    TO abflow_runtime
    USING (id = (SELECT NULLIF(current_setting('abflow.request_id', true), '')::UUID));

CREATE POLICY request_scope ON strategy_runtime.strategy_offer
    TO abflow_runtime
    USING (id = (SELECT NULLIF(current_setting('abflow.request_id', true), '')::UUID));

-- The service binds the ID with SET LOCAL. SQL inside a strategy cursor cannot change it.
REVOKE EXECUTE ON FUNCTION pg_catalog.set_config(TEXT, TEXT, BOOLEAN) FROM PUBLIC, abflow_runtime;
