WITH evaluated AS (
    SELECT o.offer_id,
           o.npv,
           CASE
               WHEN o.npv < o.cutoff_npv THEN 'NPV_CUTOFF'
               WHEN c.allow_client_commission IS FALSE AND o.client_commission_percent > 0
                   THEN 'CLIENT_COMMISSION_NOT_ALLOWED'
           END AS reject_reason
    FROM offers o
    JOIN context c ON c.id = o.id
    WHERE o.npv IS NOT NULL
),
sorted AS (
    SELECT array_agg(offer_id ORDER BY (reject_reason IS NULL) DESC, npv DESC, offer_id) AS offer_ids
    FROM evaluated
)
SELECT e.offer_id,
       CASE WHEN e.reject_reason IS NULL THEN 'AGR' ELSE 'REJ' END AS status,
       e.reject_reason,
       ranked.position::integer AS order_position
FROM sorted s
CROSS JOIN LATERAL unnest(s.offer_ids) WITH ORDINALITY AS ranked(offer_id, position)
JOIN evaluated e ON e.offer_id = ranked.offer_id;
