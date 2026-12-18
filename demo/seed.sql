CREATE SCHEMA IF NOT EXISTS demo;

CREATE TABLE IF NOT EXISTS demo.strategy_traffic (
    observed_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    request_id  UUID PRIMARY KEY,
    flow_id     UUID NOT NULL,
    scenario    TEXT NOT NULL,
    endpoint    TEXT NOT NULL,
    strategy_id TEXT,
    http_status SMALLINT,
    elapsed_ms  INTEGER NOT NULL,
    request     JSONB NOT NULL,
    response    JSONB NOT NULL
);

CREATE INDEX IF NOT EXISTS strategy_traffic_recent ON demo.strategy_traffic (observed_at DESC);

GRANT USAGE ON SCHEMA demo TO abflow_registry;
GRANT SELECT ON demo.strategy_traffic TO abflow_registry;

INSERT INTO partner_settings.cutoff_npv_settings
    (product_type, interface, channel, point_id, cutoff_npv, created_by)
VALUES
    ('BNPL', 'DOLYAME', 'ONLINE', 'd0000000-0000-4000-8000-000000000001', 15, 'demo-traffic'),
    ('BNPL', NULL, 'OFFLINE', 'd0000000-0000-4000-8000-000000000001', 10, 'demo-traffic'),
    ('BNPL', NULL, NULL, 'd0000000-0000-4000-8000-000000000002', 12, 'demo-traffic'),
    ('POS', NULL, NULL, 'd0000000-0000-4000-8000-000000000002', 8, 'demo-traffic')
ON CONFLICT DO NOTHING;

UPDATE registry.sql_strategies AS strategy
SET mode = 'enabled', active_version = initial.version
FROM (VALUES ('npv-cutoff', 3), ('random-rejection', 1)) AS initial(id, version)
WHERE strategy.id = initial.id AND strategy.active_version IS NULL
  AND EXISTS (
      SELECT 1 FROM registry.sql_strategy_versions
      WHERE strategy_id = initial.id AND version = initial.version
  );
