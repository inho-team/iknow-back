#!/bin/sh
set -eu
cd "$(dirname "$0")"
for file in V*.sql; do
  sum=$(shasum -a 256 "$file" | cut -d' ' -f1)
  psql -X -v ON_ERROR_STOP=1 -v name="$file" -v digest="$sum" <<'SQL'
BEGIN;
SELECT pg_advisory_xact_lock(712339);
CREATE TABLE IF NOT EXISTS approval_migration(name text PRIMARY KEY,digest text NOT NULL);
SELECT EXISTS(SELECT FROM approval_migration WHERE name=:'name') AS applied \gset
\if :applied
SELECT 1 / (digest=:'digest')::int FROM approval_migration WHERE name=:'name';
\else
\i :name
INSERT INTO approval_migration VALUES (:'name',:'digest');
\endif
COMMIT;
SQL
done
