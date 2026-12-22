#!/bin/bash
# First start of an empty database only: the role of the application, not owner of the tables (docs/core/DB-ROLES.md).
# Its password comes from the environment. V59 keeps a role that already exists.
set -euo pipefail
psql -v ON_ERROR_STOP=1 -U postgres -d hydra -v pw="$HYDRA_DB_APP_PASSWORD" <<'SQL'
create role hydra_app login password :'pw' nosuperuser nobypassrls nocreatedb nocreaterole noinherit;
SQL
