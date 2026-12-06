BEGIN;

CREATE SCHEMA registry;
CREATE SCHEMA partner_settings;
CREATE SCHEMA strategy_runtime;

CREATE TYPE registry.strategy_mode AS ENUM ('disabled', 'shadow', 'enabled');
CREATE TYPE registry.script_type AS ENUM ('IS_APPLICABLE', 'PRODUCT_SELECTION', 'OFFER_PROCESSING');

CREATE TABLE registry.sql_strategies (
    id              VARCHAR(100) PRIMARY KEY,
    mode            registry.strategy_mode NOT NULL DEFAULT 'disabled',
    active_version  INTEGER,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    CHECK (mode = 'disabled' OR active_version IS NOT NULL)
);

CREATE TABLE registry.sql_strategy_versions (
    strategy_id  VARCHAR(100) NOT NULL REFERENCES registry.sql_strategies(id),
    version      INTEGER NOT NULL CHECK (version > 0),
    name         VARCHAR(200) NOT NULL,
    description  TEXT,
    dco_keys     TEXT[] NOT NULL DEFAULT '{}',
    checksum     BYTEA NOT NULL,
    created_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (strategy_id, version)
);

ALTER TABLE registry.sql_strategies ADD CONSTRAINT active_strategy_version
    FOREIGN KEY (id, active_version) REFERENCES registry.sql_strategy_versions(strategy_id, version);

CREATE TABLE registry.sql_strategy_scripts (
    id              BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    strategy_id     VARCHAR(100) NOT NULL,
    version         INTEGER NOT NULL,
    script_type     registry.script_type NOT NULL,
    script_file     VARCHAR(200) NOT NULL,
    script_sql      TEXT NOT NULL CHECK (btrim(script_sql) <> ''),
    description     TEXT,
    dco             JSONB,
    execution_order INTEGER NOT NULL DEFAULT 0 CHECK (execution_order >= 0),
    enabled         BOOLEAN NOT NULL DEFAULT true,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    FOREIGN KEY (strategy_id, version) REFERENCES registry.sql_strategy_versions(strategy_id, version),
    UNIQUE (strategy_id, version, script_file),
    CHECK (dco IS NULL OR jsonb_typeof(dco) = 'array')
);

-- This function is the only registry write privilege granted to the CI publisher.
CREATE FUNCTION registry.publish_strategy(bundle JSONB) RETURNS void
LANGUAGE plpgsql SECURITY DEFINER SET search_path = pg_catalog, registry, pg_temp AS $$
DECLARE
    sid TEXT := bundle ->> 'id';
    revision INTEGER := (bundle ->> 'version')::INTEGER;
    fingerprint BYTEA := sha256(convert_to(bundle::TEXT, 'UTF8'));
BEGIN
    IF sid IS NULL OR sid !~ '^[A-Za-z0-9._-]{1,100}$' OR sid = 'fallback' OR revision IS NULL
       OR jsonb_typeof(bundle -> 'scripts') IS DISTINCT FROM 'array' THEN
        RAISE EXCEPTION 'Invalid strategy bundle';
    END IF;

    INSERT INTO sql_strategies (id) VALUES (sid) ON CONFLICT (id) DO NOTHING;
    PERFORM 1 FROM sql_strategies WHERE id = sid FOR NO KEY UPDATE;

    IF EXISTS (SELECT 1 FROM sql_strategy_versions WHERE strategy_id = sid AND version = revision) THEN
        IF NOT EXISTS (SELECT 1 FROM sql_strategy_versions
                       WHERE strategy_id = sid AND version = revision AND checksum = fingerprint) THEN
            RAISE EXCEPTION 'Strategy % version % already has different contents', sid, revision;
        END IF;
        RETURN;
    END IF;

    INSERT INTO sql_strategy_versions (strategy_id, version, name, description, dco_keys, checksum)
    VALUES (sid, revision, bundle ->> 'name', bundle ->> 'description',
            ARRAY(SELECT jsonb_array_elements_text(bundle -> 'dco_keys')), fingerprint);

    INSERT INTO sql_strategy_scripts
        (strategy_id, version, script_type, script_file, script_sql, description, dco, execution_order, enabled)
    SELECT sid, revision, script_type::registry.script_type, script_file, script_sql, description,
           NULLIF(dco, 'null'::JSONB), COALESCE(execution_order, 0), COALESCE(enabled, true)
    FROM jsonb_to_recordset(bundle -> 'scripts') AS script(
        script_type TEXT, script_file TEXT, script_sql TEXT, description TEXT, dco JSONB,
        execution_order INTEGER, enabled BOOLEAN
    );

    IF (SELECT count(DISTINCT script_type) FROM sql_strategy_scripts
        WHERE strategy_id = sid AND version = revision AND enabled) <> 3 THEN
        RAISE EXCEPTION 'Strategy % version % needs enabled scripts of all three types', sid, revision;
    END IF;
END;
$$;
REVOKE ALL ON FUNCTION registry.publish_strategy(JSONB) FROM PUBLIC;

CREATE TYPE partner_settings.cutoff_product_type AS ENUM ('BNPL', 'POS');
CREATE TYPE partner_settings.cutoff_interface_type AS ENUM ('DOLYAME', 'DB', 'SHOPPING', 'T_INSTALLMENT');
CREATE TYPE partner_settings.cutoff_channel_type AS ENUM ('ONLINE', 'OFFLINE', 'SHOPPING_POS', 'TCB_ONLINE');

CREATE TABLE partner_settings.cutoff_npv_settings (
    id           UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    product_type partner_settings.cutoff_product_type NOT NULL,
    interface    partner_settings.cutoff_interface_type,
    channel      partner_settings.cutoff_channel_type,
    point_id     UUID,
    cutoff_npv   INTEGER NOT NULL,
    created_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    created_by   TEXT,

    CHECK (
        (interface IS NULL AND (point_id IS NOT NULL OR channel IS NULL))
        OR (interface IS NOT NULL AND point_id IS NOT NULL AND channel IS NOT NULL AND (
            (interface = 'DOLYAME' AND channel IN ('ONLINE', 'OFFLINE'))
            OR (interface = 'SHOPPING' AND channel = 'SHOPPING_POS')
            OR (interface = 'T_INSTALLMENT' AND channel = 'TCB_ONLINE')
        ))
    ),
    UNIQUE NULLS NOT DISTINCT (product_type, interface, channel, point_id)
);

CREATE TABLE partner_settings.cutoff_npv_default (
    singleton BOOLEAN PRIMARY KEY DEFAULT true CHECK (singleton),
    cutoff_npv INTEGER NOT NULL
);
INSERT INTO partner_settings.cutoff_npv_default (cutoff_npv) VALUES (0);

CREATE FUNCTION partner_settings.resolve_cutoff(product TEXT, request_interface TEXT, request_channel TEXT, request_point UUID, incoming_cutoff NUMERIC)
RETURNS NUMERIC LANGUAGE sql STABLE SECURITY DEFINER SET search_path = pg_catalog, partner_settings, pg_temp AS $$
    SELECT COALESCE(
        (SELECT cutoff_npv FROM cutoff_npv_settings
         WHERE product_type = CASE
             WHEN pg_input_is_valid(product, 'partner_settings.cutoff_product_type')
             THEN product::partner_settings.cutoff_product_type
         END
           AND (interface IS NULL OR interface::TEXT = request_interface)
           AND (channel IS NULL OR channel::TEXT = request_channel)
           AND (point_id IS NULL OR point_id = request_point)
         ORDER BY (interface IS NOT NULL) DESC, (channel IS NOT NULL) DESC, (point_id IS NOT NULL) DESC
         LIMIT 1),
        incoming_cutoff,
        (SELECT cutoff_npv FROM cutoff_npv_default WHERE singleton)
    );
$$;
REVOKE ALL ON FUNCTION partner_settings.resolve_cutoff(TEXT, TEXT, TEXT, UUID, NUMERIC) FROM PUBLIC;

CREATE FUNCTION strategy_runtime.prepare_request(request_id UUID) RETURNS void
LANGUAGE plpgsql SET search_path = pg_catalog, pg_temp AS $$
BEGIN
    CREATE TEMP TABLE request_scope (id UUID PRIMARY KEY) ON COMMIT DROP;
    INSERT INTO pg_temp.request_scope VALUES (request_id);

    CREATE TEMP TABLE strategy_context (
        id                      UUID PRIMARY KEY,
        amount                  NUMERIC,
        interface_type          TEXT,
        channel                 TEXT,
        sub_channel             TEXT,
        platform                TEXT,
        sso_id                  TEXT,
        point_id                TEXT,
        product_types           TEXT[] NOT NULL,
        allow_client_commission BOOLEAN,
        dco_results             JSONB,
        additional_fields       JSONB,
        partner                 JSONB,
        created_at              TIMESTAMPTZ NOT NULL DEFAULT now()
    ) ON COMMIT DROP;

    CREATE TEMP TABLE strategy_offer (
        id                        UUID NOT NULL,
        offer_id                  TEXT NOT NULL,
        product_type              TEXT NOT NULL,
        offer_pid                 TEXT,
        fin_institute             TEXT,
        tariff_settings           JSONB,
        max_term                  INT,
        max_term_type             TEXT,
        application_id            TEXT,
        client_commission_percent NUMERIC,
        npv                       NUMERIC,
        cutoff_npv                NUMERIC,
        status                    TEXT,
        reject_reason             TEXT,
        order_position            INT,
        dco_results               JSONB,
        created_at                TIMESTAMPTZ NOT NULL DEFAULT now(),
        first_payment_percent     INTEGER,
        partner_crm_id            TEXT,
        interface_type            TEXT,
        PRIMARY KEY (id, offer_id)
    ) ON COMMIT DROP;

    CREATE TEMP VIEW context AS SELECT c.* FROM pg_temp.strategy_context c JOIN pg_temp.request_scope r USING (id);
    CREATE TEMP VIEW offers AS SELECT o.* FROM pg_temp.strategy_offer o JOIN pg_temp.request_scope r USING (id);
END;
$$;
REVOKE ALL ON FUNCTION strategy_runtime.prepare_request(UUID) FROM PUBLIC;

CREATE FUNCTION strategy_runtime.run_script(script TEXT, max_rows INTEGER) RETURNS SETOF JSONB
LANGUAGE plpgsql STABLE SET search_path = pg_catalog, pg_temp AS $$
DECLARE
    result RECORD;
    row_count INTEGER := 0;
BEGIN
    -- The dynamic cursor accepts one row-producing statement. STABLE forbids DML inside it.
    FOR result IN EXECUTE script LOOP
        row_count := row_count + 1;
        IF row_count > max_rows THEN
            RAISE EXCEPTION 'Strategy script returned more than % rows', max_rows;
        END IF;
        RETURN NEXT to_jsonb(result);
    END LOOP;
END;
$$;
REVOKE ALL ON FUNCTION strategy_runtime.run_script(TEXT, INTEGER) FROM PUBLIC;

COMMIT;
