GRANT USAGE ON SCHEMA strategy_runtime TO abflow_runtime, abflow_registry;
GRANT SELECT, INSERT ON strategy_runtime.strategy_context, strategy_runtime.strategy_offer TO abflow_runtime;
GRANT UPDATE (status, order_position, reject_reason) ON strategy_runtime.strategy_offer TO abflow_runtime;
GRANT SELECT ON strategy_runtime.context, strategy_runtime.offers TO abflow_runtime;
