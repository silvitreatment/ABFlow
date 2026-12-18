BEGIN;

\ir migrations/008_cutoff_point_index.sql
\ir migrations/014_strategy_registry_access.sql
\ir migrations/015_cutoff_access.sql
\ir migrations/016_request_access.sql

ALTER POLICY request_workspace ON strategy_runtime.strategy_context TO abflow_runtime;
ALTER POLICY request_workspace ON strategy_runtime.strategy_offer TO abflow_runtime;

DROP POLICY IF EXISTS request_cleanup ON strategy_runtime.strategy_context;
DROP POLICY IF EXISTS request_cleanup ON strategy_runtime.strategy_offer;
\ir migrations/017_request_cleanup_access.sql

REVOKE USAGE ON SCHEMA partner_settings FROM abflow_runtime;
REVOKE TEMPORARY ON DATABASE :"DBNAME" FROM abflow_runtime;

DROP FUNCTION IF EXISTS strategy_runtime.purge_expired_requests(INTEGER, INTEGER);
DROP FUNCTION strategy_runtime.prepare_request(UUID);
DROP FUNCTION strategy_runtime.run_script(TEXT, INTEGER);
DROP FUNCTION partner_settings.resolve_cutoff(TEXT, TEXT, TEXT, UUID, NUMERIC);
DROP FUNCTION partner_settings.lookup_cutoff(TEXT, TEXT, TEXT, UUID);
DROP FUNCTION IF EXISTS partner_settings.point_cutoff_rules(TEXT, UUID);
DROP FUNCTION IF EXISTS partner_settings.cutoff_defaults();
DROP FUNCTION registry.publish_strategy(JSONB);

\ir migrations/018_request_id_isolation.sql
\ir migrations/019_strategy_editor_data.sql

COMMIT;
