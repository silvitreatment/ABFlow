CREATE POLICY request_cleanup ON strategy_runtime.strategy_context
    TO abflow_registry
    USING (created_at < statement_timestamp() - INTERVAL '1 second')
    WITH CHECK (false);

CREATE POLICY request_cleanup ON strategy_runtime.strategy_offer
    TO abflow_registry
    USING (created_at < statement_timestamp() - INTERVAL '1 second')
    WITH CHECK (false);

-- A row-locking SELECT needs UPDATE privilege on at least one column.
-- The policy's WITH CHECK still denies changes to row contents.
GRANT SELECT (workspace, id, created_at), UPDATE (created_at), DELETE
    ON strategy_runtime.strategy_context TO abflow_registry;
GRANT SELECT (workspace, id, offer_id, created_at), UPDATE (created_at), DELETE
    ON strategy_runtime.strategy_offer TO abflow_registry;
