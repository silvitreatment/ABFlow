SELECT requested.product_type
FROM context c
CROSS JOIN LATERAL unnest(c.product_types) WITH ORDINALITY AS requested(product_type, position)
ORDER BY requested.position;
