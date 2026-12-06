SELECT EXISTS (
    SELECT 1 FROM context WHERE interface_type = 'DOLYAME' AND amount > 0
) AS applicable;
