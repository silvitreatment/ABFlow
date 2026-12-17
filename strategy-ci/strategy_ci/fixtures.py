import json
import time
from urllib.error import HTTPError
from urllib.request import Request, urlopen

from .bundle import read_json, require


ENDPOINTS = {"product_selection", "offer_processing"}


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
