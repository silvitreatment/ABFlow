#!/usr/bin/env python3
"""Send synthetic local traffic and record the actual HTTP exchanges in PostgreSQL."""

import argparse
import json
import os
from random import randint
from time import monotonic, sleep
from urllib.error import HTTPError, URLError
from urllib.request import Request, urlopen
from uuid import uuid4

import psycopg
from psycopg.types.json import Jsonb


def scenario_inputs():
    online = {"name": "Dolyame", "channel": "Online"}
    offline = {"name": "Dolyame", "channel": "Offline"}
    yield "npv-online", online, "demo-1", "npv-cutoff", 15, True
    yield "npv-no-commission", offline, "demo-2", "npv-cutoff", 10, False
    for label, sso in (("ab-control", "fixture-control-2"), ("ab-test", "fixture-test-1")):
        yield label, {"name": "DB", "ssoId": sso}, sso, "random-rejection", 12, False
    shopping = {"name": "Shopping", "channel": "SHOPPING_POS", "ssoId": "demo-3"}
    yield "shopping-fallback", shopping, "demo-3", "fallback", 12, False


def call(connection, url, flow, scenario, endpoint, payload):
    request_id = uuid4()
    request = Request(
        f"{url}/v2/{endpoint}", data=json.dumps(payload).encode(),
        headers={"Content-Type": "application/json", "X-Request-Id": str(request_id)},
    )
    started = monotonic()
    status = None
    try:
        try:
            with urlopen(request, timeout=8) as result:
                status, body = result.status, result.read()
        except HTTPError as error:
            with error:
                status, body = error.code, error.read()
        try:
            response = json.loads(body)
        except ValueError:
            response = {"body": body.decode(errors="replace")}
    except (URLError, TimeoutError) as error:
        response = {"error": str(error)}
    elapsed_ms = round((monotonic() - started) * 1000)
    strategy_id = response.get("strategy", {}).get("strategyId") if isinstance(response, dict) else None
    connection.execute(
        """
        INSERT INTO demo.strategy_traffic
            (request_id, flow_id, scenario, endpoint, strategy_id, http_status, elapsed_ms, request, response)
        VALUES (%s, %s, %s, %s, %s, %s, %s, %s, %s)
        """,
        (request_id, flow, scenario, endpoint, strategy_id, status, elapsed_ms, Jsonb(payload), Jsonb(response)),
    )
    print(json.dumps({
        "requestId": str(request_id), "flowId": str(flow), "scenario": scenario, "endpoint": endpoint,
        "status": status, "elapsedMs": elapsed_ms, "request": payload, "response": response,
    }, ensure_ascii=False), flush=True)
    return strategy_id


def run(connection, url, description):
    scenario, interface, sso, expected_strategy, cutoff, commission = description
    flow = uuid4()
    point = 1 if interface["name"] == "Dolyame" else 2
    context = {
        "amount": randint(500, 15000),
        "interface": interface,
        "partner": {"pointId": f"d0000000-0000-4000-8000-00000000000{point}", "pointName": f"Demo {point}"},
        "additionalFields": {"allow_client_commission": str(commission).lower()},
    }
    selected = call(connection, url, flow, scenario, "product_selection", {
        **context, "productTypes": ["BNPL", "POS"],
    })
    call(connection, url, flow, scenario, "offer_processing", {
        **context, "strategyId": selected or expected_strategy, "ssoId": sso,
        "bnplOffers": [
            {"offerId": "low", "npv": cutoff - randint(1, 5), "clientCommissionPercent": 0},
            {"offerId": "on-cutoff", "npv": cutoff, "clientCommissionPercent": 0},
            {"offerId": "high-with-fee", "npv": cutoff + randint(1, 10), "clientCommissionPercent": 2},
            {"offerId": "high-no-fee", "npv": cutoff + randint(1, 10), "clientCommissionPercent": 0},
            {"offerId": "no-npv", "maxTerm": 6},
        ],
        "posOffers": [{"offerId": "pos", "npv": 14, "maxTerm": 12}],
    })


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--url", default="http://127.0.0.1:8080")
    parser.add_argument("--interval", type=float, default=8, help="Seconds between simulated applications")
    parser.add_argument("--cycles", type=int, default=0, help="Rounds through all scenarios; 0 runs continuously")
    args = parser.parse_args()
    if args.interval < 0 or args.cycles < 0 or (args.cycles == 0 and args.interval == 0):
        parser.error("Use a nonnegative cycle count and a positive interval for continuous traffic")

    with psycopg.connect(os.environ["ABFLOW_DEMO_DSN"], autocommit=True, connect_timeout=3) as connection:
        rounds = 0
        while args.cycles == 0 or rounds < args.cycles:
            for scenario in scenario_inputs():
                run(connection, args.url.rstrip("/"), scenario)
                sleep(args.interval)
            rounds += 1


if __name__ == "__main__":
    try:
        main()
    except KeyboardInterrupt:
        pass
