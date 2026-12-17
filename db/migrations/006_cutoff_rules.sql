CREATE TABLE partner_settings.cutoff_npv_settings (
    id           UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    product_type partner_settings.cutoff_product_type NOT NULL,
    interface    partner_settings.cutoff_interface_type,
    channel      partner_settings.cutoff_channel_type,
    point_id     UUID,
    cutoff_npv   INTEGER NOT NULL,
    created_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    created_by   TEXT,

    CHECK (
        (interface IS NULL AND (point_id IS NOT NULL OR channel IS NULL))
        OR (interface IS NOT NULL AND point_id IS NOT NULL AND channel IS NOT NULL AND (
            (interface = 'DOLYAME' AND channel IN ('ONLINE', 'OFFLINE'))
            OR (interface = 'SHOPPING' AND channel = 'SHOPPING_POS')
            OR (interface = 'T_INSTALLMENT' AND channel = 'TCB_ONLINE')
        ))
    ),
    UNIQUE NULLS NOT DISTINCT (product_type, interface, channel, point_id)
);
