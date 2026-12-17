#!/usr/bin/env bash
set -euo pipefail

export LC_ALL=C
db_dir=/opt/abflow
files=(--file "$db_dir/roles.sql")
for migration in "$db_dir"/migrations/[0-9][0-9][0-9]_*.sql; do
    files+=(--file "$migration")
done

psql --single-transaction --set=ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname "$POSTGRES_DB" \
    --set=db_name="$POSTGRES_DB" \
    --set=registry_password="$ABFLOW_REGISTRY_PASSWORD" \
    --set=runtime_password="$ABFLOW_RUNTIME_PASSWORD" \
    --set=publisher_password="$ABFLOW_PUBLISHER_PASSWORD" \
    "${files[@]}"
