GRANT USAGE ON SCHEMA registry TO abflow_registry, abflow_publisher;
GRANT SELECT ON registry.sql_strategies, registry.sql_strategy_versions, registry.sql_strategy_scripts
    TO abflow_registry;

GRANT INSERT (id) ON registry.sql_strategies TO abflow_publisher;
GRANT SELECT (strategy_id, version, checksum),
      INSERT (strategy_id, version, name, description, dco_keys, checksum)
    ON registry.sql_strategy_versions TO abflow_publisher;
GRANT INSERT (strategy_id, version, script_type, script_file, script_sql, description, dco, execution_order, enabled)
    ON registry.sql_strategy_scripts TO abflow_publisher;
