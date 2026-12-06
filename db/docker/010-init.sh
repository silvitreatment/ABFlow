#!/usr/bin/env bash
set -euo pipefail

psql --set=ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname "$POSTGRES_DB" \
    --file /opt/abflow/migrations/001_initial.sql
psql --set=ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname "$POSTGRES_DB" \
    --set=db_name="$POSTGRES_DB" \
    --set=registry_password="$ABFLOW_REGISTRY_PASSWORD" \
    --set=runtime_password="$ABFLOW_RUNTIME_PASSWORD" \
    --set=publisher_password="$ABFLOW_PUBLISHER_PASSWORD" \
    --file /opt/abflow/roles.sql
psql --set=ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname "$POSTGRES_DB" \
    --file /opt/abflow/migrations/002_cutoff_and_workspace.sql
