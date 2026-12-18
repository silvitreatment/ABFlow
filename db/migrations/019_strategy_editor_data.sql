ALTER TABLE registry.sql_strategy_versions ADD COLUMN editor_data JSONB;

GRANT SELECT (editor_data), INSERT (editor_data)
    ON registry.sql_strategy_versions TO abflow_publisher;
