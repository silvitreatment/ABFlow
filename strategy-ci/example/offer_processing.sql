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
)
SELECT offer_id,
       CASE WHEN reject_reason IS NULL THEN 'AGR' ELSE 'REJ' END AS status,
       reject_reason,
       (row_number() OVER (
           ORDER BY (reject_reason IS NULL) DESC, npv DESC, offer_id
       ))::integer AS order_position
FROM evaluated;
