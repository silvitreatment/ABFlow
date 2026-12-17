SELECT o.offer_id,
       'REJ'::text AS status,
       NULL::integer AS order_position,
       'Отказ: тестовая группа рандомного отказа'::text AS reject_reason
FROM offers o
JOIN context c ON c.id = o.id
WHERE o.product_type = 'BNPL'
  AND c.interface_type <> 'SHOPPING'
  AND c.allow_client_commission IS FALSE
  AND c.dco_results ->> 'octopus/random_reject_new' = 'test';
