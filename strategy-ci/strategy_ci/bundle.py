import json
from pathlib import Path
import re

SCRIPT_TYPES = {"IS_APPLICABLE", "PRODUCT_SELECTION", "OFFER_PROCESSING"}


def read_json(path):
    return json.loads(path.read_text(encoding="utf-8"))


def require(condition, message):
    if not condition:
        raise ValueError(message)


def validate_identity(strategy):
    sid, version = strategy.get("id"), strategy.get("version")
    require(isinstance(sid, str) and sid != "fallback" and re.fullmatch(r"[A-Za-z0-9._-]{1,100}", sid),
            "id must contain 1–100 ASCII letters, digits, dots, underscores or hyphens and cannot equal fallback")
    require(type(version) is int and 0 < version <= 2147483647, "version must be a positive int32")


def require_enabled_scripts(scripts):
    require(isinstance(scripts, list) and {s["script_type"] for s in scripts if s.get("enabled", True)} == SCRIPT_TYPES,
            "Each strategy needs all three enabled script types")


def bundle(manifest):
    definition = read_json(manifest)
    allowed_fields = {"id", "version", "name", "description", "dco_keys", "scripts"}
    require(isinstance(definition, dict) and definition.keys() <= allowed_fields,
            "Unexpected manifest fields")
    validate_identity(definition)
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
        compiled.append({**script, "script_file": relative.as_posix(), "script_sql": text,
                         "execution_order": order, "enabled": enabled})
    require_enabled_scripts(compiled)
    return {**definition, "dco_keys": keys, "scripts": compiled}
