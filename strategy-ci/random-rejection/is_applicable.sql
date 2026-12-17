SELECT EXISTS (
    SELECT 1
    FROM context
    WHERE interface_type <> 'SHOPPING'
      AND allow_client_commission IS FALSE
) AS applicable;
