#!/usr/bin/env python3
"""Build a versioned SQL bundle, run its HTTP fixtures, or publish it to PostgreSQL."""

import argparse
import json
from pathlib import Path
import sys

from strategy_ci.bundle import bundle
from strategy_ci.fixtures import fixtures
from strategy_ci.postgres import check_sql, publish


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
