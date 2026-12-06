SELECT offer_id,
       CASE WHEN npv < cutoff_npv THEN 'REJ' ELSE 'AGR' END AS status,
       CASE WHEN npv < cutoff_npv THEN 'NPV_CUTOFF' END AS reject_reason,
       (row_number() OVER (ORDER BY npv DESC NULLS LAST, offer_id))::integer AS order_position
FROM offers
WHERE npv IS NOT NULL;
