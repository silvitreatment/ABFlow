#!/usr/bin/env python3
"""Build a versioned SQL bundle, run its HTTP fixtures, or publish it to PostgreSQL."""

import argparse
import json
import os
from pathlib import Path
import re
import sys
import time
from urllib.error import HTTPError
from urllib.request import Request, urlopen

SCRIPT_TYPES = {"IS_APPLICABLE", "PRODUCT_SELECTION", "OFFER_PROCESSING"}
ENDPOINTS = {"product_selection", "offer_processing"}


def read_json(path):
    return json.loads(path.read_text(encoding="utf-8"))


def require(condition, message):
    if not condition:
        raise ValueError(message)


def bundle(manifest):
    definition = read_json(manifest)
    allowed_fields = {"id", "version", "name", "description", "dco_keys", "scripts"}
    require(isinstance(definition, dict) and definition.keys() <= allowed_fields,
            "Unexpected manifest fields")
    sid = definition.get("id")
    require(isinstance(sid, str) and sid != "fallback" and re.fullmatch(r"[A-Za-z0-9._-]{1,100}", sid),
            "id must contain 1–100 ASCII letters, digits, dots, underscores or hyphens and cannot equal fallback")
    version = definition.get("version")
    require(type(version) is int and 0 < version <= 2147483647, "version must be a positive int32")
    name = definition.get("name")
    require(isinstance(name, str) and 0 < len(name.strip()) <= 200 and len(name) <= 200, "Invalid strategy name")
    require(definition.get("description") is None or isinstance(definition["description"], str),
            "description must be a string")
    keys = definition.get("dco_keys", [])
    require(isinstance(keys, list) and all(isinstance(key, str) and key for key in keys),
            "dco_keys must contain nonempty strings")
    require(len(keys) == len(set(keys)), "Duplicate dco_keys")
    root = manifest.resolve().parent
    scripts = definition.get("scripts")
    require(isinstance(scripts, list) and scripts, "scripts must be a nonempty array")
    files = set()
    enabled_types = set()
    compiled = []
    for script in scripts:
        script_fields = {"script_type", "script_file", "description", "dco", "execution_order", "enabled"}
        require(isinstance(script, dict) and script.keys() <= script_fields, "Unexpected script fields")
        kind = script.get("script_type")
        require(isinstance(kind, str) and kind in SCRIPT_TYPES, f"Unknown script type {kind!r}")
        filename = script.get("script_file")
        require(isinstance(filename, str) and len(filename) <= 200, "Invalid script_file")
        relative = Path(filename)
        require(not relative.is_absolute() and ".." not in relative.parts and relative.suffix == ".sql",
                f"Expected a relative SQL path for {filename!r}")
        source = (root / relative).resolve()
        require(source.is_relative_to(root) and source.is_file(), f"Missing SQL file {filename!r}")
        require(source not in files, f"Duplicate SQL file {filename!r}")
        files.add(source)
        text = source.read_text(encoding="utf-8")
        require(text.strip() and len(text.encode("utf-8")) <= 256 * 1024, f"Empty or oversized SQL file {filename!r}")
        require(script.get("description") is None or isinstance(script["description"], str),
                f"{filename}: description must be a string")
        order = script.get("execution_order", 0)
        require(type(order) is int and 0 <= order <= 2147483647, f"{filename}: invalid execution_order")
        enabled = script.get("enabled", True)
        require(type(enabled) is bool, f"{filename}: enabled must be boolean")
        conditions = script.get("dco")
        require(conditions is None or (
            isinstance(conditions, list) and all(
                isinstance(condition, dict) and set(condition) == {"dco_key", "dco_value"}
                and condition["dco_key"] in keys for condition in conditions
            )), f"{filename}: invalid DCO conditions")
        if enabled:
            enabled_types.add(kind)
        compiled.append({**script, "script_file": relative.as_posix(), "script_sql": text,
                         "execution_order": order, "enabled": enabled})
    require(enabled_types == SCRIPT_TYPES, "Each strategy needs all three enabled script types")
    return {**definition, "dco_keys": keys, "scripts": compiled}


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


def fixtures(path, bundle_path, base_url, wait_seconds):
    cases = read_json(path)
    sid = read_json(bundle_path)["id"]
    require(isinstance(cases, list) and all(isinstance(case, dict) for case in cases),
            "Fixtures must be an array of objects")
    require({case.get("endpoint") for case in cases} == ENDPOINTS, "Fixtures must exercise both endpoints")
    evaluated = {
        case["endpoint"] for case in cases
        if case.get("status", 200) == 200 and isinstance(case.get("response"), dict)
        and (case["response"].get("strategy") or {}).get("strategyId") == sid
    }
    require(evaluated == ENDPOINTS, "Both endpoints must have a successful fixture for the strategy being published")
    for case in cases:
        require(isinstance(case.get("request"), dict) and "response" in case, "Expected request and response")
        method = Request(f"{base_url.rstrip('/')}/v2/{case['endpoint']}", method="POST",
                         headers={"Content-Type": "application/json"},
                         data=json.dumps(case["request"], allow_nan=False).encode("utf-8"))
        expected = case.get("status", 200), case["response"]
        deadline = time.monotonic() + wait_seconds
        while True:
            try:
                with urlopen(method, timeout=15) as result:
                    actual = result.status, json.load(result)
            except HTTPError as error:
                with error:
                    actual = error.code, json.load(error)
            except OSError as error:
                actual = str(error)
            if actual == expected:
                break
            if time.monotonic() >= deadline:
                raise ValueError(f"{case.get('name', case['endpoint'])}: expected {expected!r}, received {actual!r}")
            time.sleep(0.5)
        print(f"PASS {case.get('name', case['endpoint'])}")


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


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    commands = parser.add_subparsers(dest="command", required=True)
    pack = commands.add_parser("bundle")
    pack.add_argument("manifest", type=Path)
    pack.add_argument("output", type=Path)
    sql = commands.add_parser("check-sql")
    sql.add_argument("bundle", type=Path)
    verify = commands.add_parser("verify")
    verify.add_argument("fixtures", type=Path)
    verify.add_argument("bundle", type=Path)
    verify.add_argument("--url", default="http://localhost:8080")
    verify.add_argument("--wait", type=float, default=0)
    deploy = commands.add_parser("publish")
    deploy.add_argument("bundle", type=Path)
    args = parser.parse_args()
    if args.command == "bundle":
        args.output.write_text(json.dumps(bundle(args.manifest), ensure_ascii=False, allow_nan=False, indent=2) + "\n",
                               encoding="utf-8")
    elif args.command == "check-sql":
        check_sql(args.bundle)
    elif args.command == "verify":
        fixtures(args.fixtures, args.bundle, args.url, args.wait)
    else:
        publish(args.bundle)


if __name__ == "__main__":
    try:
        main()
    except (ValueError, KeyError, OSError) as error:
        sys.exit(str(error))
