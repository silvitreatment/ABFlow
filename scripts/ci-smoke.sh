#!/usr/bin/env bash
# Only run against a disposable CI database. This activates the example.
set -euo pipefail
cd "$(dirname "$0")/.."
[[ ${COMPOSE_PROJECT_NAME:-} == abflow-ci* ]] || { echo 'Expected an isolated abflow-ci project' >&2; exit 1; }

url="http://$(docker compose port frontend 80)"
auth="Authorization: Bearer ${ABFLOW_PUBLICATION_TOKEN:?}"
bundle=strategy-ci/target/example-bundle.json
fixtures=strategy-ci/example/fixtures.json
curl -fsS "$url/" | grep -q 'id="root"'
curl -fsS "$url/swagger/" | grep -q 'SwaggerUIBundle'
curl -fsS "$url/openapi-spec.yaml" | cmp - openapi-spec.yaml
[[ $(curl -fsS "$url/health/ready") == ready ]]
[[ $(curl -sS -o /dev/null -w '%{http_code}' "$url/admin/session") == 401 ]]
[[ $(curl -fsS -H "$auth" "$url/admin/session") == publisher ]]

payload=$(jq --rawfile fixtures "$fixtures" '{bundle: ., fixtures: $fixtures, offerFilters: []}' "$bundle")
publish() {
  curl -sS -H 'Content-Type: application/json' --data-binary "$payload" "$@" "$url/admin/strategies/versions"
}
[[ $(publish -H 'Authorization: Bearer invalid' -o /dev/null -w '%{http_code}') == 401 ]]
version=$(publish -f -H "$auth" | jq -er '.version')
[[ $version == "$(jq -r '.version' "$bundle")" ]]
docker compose exec -T postgres psql -U abflow_admin -d abflow -v ON_ERROR_STOP=1 -v version="$version" <<'SQL'
UPDATE registry.sql_strategies SET active_version = :'version', mode = 'enabled' WHERE id = 'npv-cutoff';
SQL
python3 strategy-ci/strategy.py verify "$fixtures" "$bundle" --url "$url" --wait 20
