SELECT product_type
FROM context
CROSS JOIN LATERAL unnest(product_types) AS product_type
WHERE product_type IN ('BNPL', 'POS')
ORDER BY product_type;
