BEGIN;

CREATE ROLE abflow_registry LOGIN PASSWORD :'registry_password';
CREATE ROLE abflow_runtime LOGIN PASSWORD :'runtime_password';
CREATE ROLE abflow_publisher LOGIN PASSWORD :'publisher_password';

REVOKE TEMPORARY ON DATABASE :"db_name" FROM PUBLIC;
REVOKE CREATE ON SCHEMA public FROM PUBLIC;
GRANT TEMPORARY ON DATABASE :"db_name" TO abflow_runtime;

GRANT USAGE ON SCHEMA registry TO abflow_registry, abflow_publisher;
GRANT SELECT ON registry.sql_strategies, registry.sql_strategy_versions, registry.sql_strategy_scripts TO abflow_registry;
GRANT EXECUTE ON FUNCTION registry.publish_strategy(JSONB) TO abflow_publisher;

GRANT USAGE ON SCHEMA strategy_runtime, partner_settings TO abflow_runtime;
GRANT EXECUTE ON FUNCTION strategy_runtime.prepare_request(UUID), strategy_runtime.run_script(TEXT, INTEGER) TO abflow_runtime;
GRANT EXECUTE ON FUNCTION partner_settings.resolve_cutoff(TEXT, TEXT, TEXT, UUID, NUMERIC) TO abflow_runtime;

COMMIT;
