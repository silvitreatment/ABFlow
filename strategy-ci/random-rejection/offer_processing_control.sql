WITH bnpl AS (
    SELECT o.offer_id, o.npv, o.cutoff_npv, o.client_commission_percent
    FROM offers o
    JOIN context c ON c.id = o.id
    WHERE o.product_type = 'BNPL'
      AND c.interface_type <> 'SHOPPING'
      AND c.allow_client_commission IS FALSE
      AND (c.dco_results ->> 'octopus/random_reject_new') IS DISTINCT FROM 'test'
),
control AS (
    SELECT EXISTS (SELECT 1 FROM bnpl WHERE npv > cutoff_npv) AS has_good_npv,
           (
               SELECT offer_id
               FROM bnpl
               WHERE client_commission_percent = 0
               ORDER BY offer_id COLLATE "C"
               LIMIT 1
           ) AS selected_offer
),
decisions AS (
    SELECT o.offer_id,
           CASE
               WHEN NOT c.has_good_npv THEN 'Отказ: нет оффера с NPV выше порога'
               WHEN c.selected_offer IS NULL THEN 'Отказ: нет оффера с нулевой комиссией'
               WHEN o.offer_id <> c.selected_offer THEN 'Отказ: выбран оффер с нулевой комиссией'
           END AS reject_reason
    FROM bnpl o
    CROSS JOIN control c
)
SELECT offer_id,
       CASE WHEN reject_reason IS NULL THEN 'AGR' ELSE 'REJ' END AS status,
       NULL::integer AS order_position,
       reject_reason
FROM decisions;
