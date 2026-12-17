GRANT USAGE ON SCHEMA partner_settings TO abflow_registry;
GRANT SELECT (product_type, interface, channel, point_id, cutoff_npv)
    ON partner_settings.cutoff_npv_settings TO abflow_registry;
GRANT SELECT ON partner_settings.cutoff_npv_default TO abflow_registry;
