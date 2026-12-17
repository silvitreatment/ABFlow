CREATE INDEX IF NOT EXISTS cutoff_npv_settings_product_point_idx
    ON partner_settings.cutoff_npv_settings (product_type, point_id)
    WHERE point_id IS NOT NULL;
