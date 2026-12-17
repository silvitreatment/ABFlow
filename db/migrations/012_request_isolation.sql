ALTER TABLE strategy_runtime.strategy_context ENABLE ROW LEVEL SECURITY;
ALTER TABLE strategy_runtime.strategy_offer ENABLE ROW LEVEL SECURITY;

-- Bind access to the database transaction identity, independent of caller-supplied RequestId or settings.
CREATE POLICY request_workspace ON strategy_runtime.strategy_context
    TO abflow_runtime
    USING (workspace = (SELECT pg_current_xact_id_if_assigned()))
    WITH CHECK (workspace = pg_current_xact_id());
CREATE POLICY request_workspace ON strategy_runtime.strategy_offer
    TO abflow_runtime
    USING (workspace = (SELECT pg_current_xact_id_if_assigned()))
    WITH CHECK (workspace = pg_current_xact_id());
