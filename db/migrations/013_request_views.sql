CREATE VIEW strategy_runtime.context WITH (security_invoker = true) AS
    SELECT id, amount, interface_type, channel, sub_channel, platform, sso_id, point_id,
           product_types, allow_client_commission, dco_results, additional_fields, partner, created_at
    FROM strategy_runtime.strategy_context;

CREATE VIEW strategy_runtime.offers WITH (security_invoker = true) AS
    SELECT o.id, o.offer_id, o.product_type, o.offer_pid, o.fin_institute, o.tariff_settings, o.max_term, o.max_term_type,
           o.application_id, o.client_commission_percent, o.npv, o.cutoff_npv, o.status, o.reject_reason, o.order_position,
           o.dco_results, o.created_at, o.first_payment_percent, o.partner_crm_id, o.interface_type
    FROM strategy_runtime.strategy_offer o
    JOIN strategy_runtime.strategy_context c USING (workspace, id);
