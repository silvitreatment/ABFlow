import os
import re

from .bundle import SCRIPT_TYPES, read_json, require


def check_sql(path):
    import psycopg

    strategy = read_json(path)
    with psycopg.connect(os.environ["ABFLOW_RUNTIME_DSN"]) as connection:
        for script in strategy["scripts"]:
            with connection.transaction(force_rollback=True):
                connection.execute("SET LOCAL statement_timeout = '2s'")
                connection.execute("SET LOCAL search_path = pg_catalog, strategy_runtime, pg_temp")
                connection.execute("DECLARE validation_cursor CURSOR FOR " + script["script_sql"], prepare=True)
            print(f"PASS {script['script_file']}")


def publish(path):
    import psycopg
    from psycopg.types.json import Jsonb

    strategy = read_json(path)
    sid, version, scripts = strategy["id"], strategy["version"], strategy["scripts"]
    require(isinstance(sid, str) and sid != "fallback" and re.fullmatch(r"[A-Za-z0-9._-]{1,100}", sid),
            "Invalid strategy id")
    require(type(version) is int and 0 < version <= 2147483647, "version must be a positive int32")
    require(isinstance(scripts, list) and {s["script_type"] for s in scripts if s.get("enabled", True)} == SCRIPT_TYPES,
            "Each strategy needs all three enabled script types")

    with psycopg.connect(os.environ["ABFLOW_PUBLISH_DSN"]) as connection:
        # Keep the checksum format of versions published before the CI change.
        checksum, = connection.execute(
            "SELECT sha256(convert_to(%s::jsonb::text, 'UTF8'))", (Jsonb(strategy),)
        ).fetchone()
        connection.execute("INSERT INTO registry.sql_strategies (id) VALUES (%s) ON CONFLICT DO NOTHING", (sid,))
        inserted = connection.execute(
            """
            INSERT INTO registry.sql_strategy_versions (strategy_id, version, name, description, dco_keys, checksum)
            VALUES (%s, %s, %s, %s, %s, %s)
            ON CONFLICT (strategy_id, version) DO NOTHING
            """,
            (sid, version, strategy["name"], strategy.get("description"), strategy.get("dco_keys", []), checksum)
        )
        if inserted.rowcount == 0:
            saved_checksum, = connection.execute(
                "SELECT checksum FROM registry.sql_strategy_versions WHERE strategy_id = %s AND version = %s",
                (sid, version)
            ).fetchone()
            require(saved_checksum == checksum, f"Strategy {sid} version {version} already has different contents")
        else:
            with connection.cursor() as cursor:
                cursor.executemany(
                    """
                    INSERT INTO registry.sql_strategy_scripts
                        (strategy_id, version, script_type, script_file, script_sql,
                         description, dco, execution_order, enabled)
                    VALUES (%s, %s, %s, %s, %s, %s, %s, %s, %s)
                    """,
                    [
                        (sid, version, s["script_type"], s["script_file"], s["script_sql"],
                         s.get("description"), Jsonb(s["dco"]) if s.get("dco") is not None else None,
                         s.get("execution_order", 0), s.get("enabled", True))
                        for s in scripts
                    ]
                )
    print(f"Published {sid} version {version}")
