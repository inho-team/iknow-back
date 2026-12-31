#!/bin/sh
set -eu
: "${PGDATABASE:?Select the target database explicitly}"
cd "$(dirname "$0")"
resources=../example/core/application/src/storage/resources
digest=$(shasum -a 256 "$resources/schema.sql" "$resources/workflows-v2.sql" | shasum -a 256 | cut -d' ' -f1)
digest3=$(shasum -a 256 "$resources/workflows-v3.sql" | cut -d' ' -f1)
test -n "$digest3"
# One psql session keeps the advisory lock across the immutable v1-v3 transaction
# and the autocommit statements required by PostgreSQL concurrent indexes.
plan=$(mktemp)
trap 'rm -f "$plan"' EXIT
cat > "$plan" <<'SQL'
SET lock_timeout='5s';
SET statement_timeout='60s';
SELECT pg_advisory_lock(82047401);
\i migrate.sql
SELECT EXISTS (SELECT FROM workflow_migration WHERE version > :last) AS future
\gset
\if :future
  DO $$ BEGIN RAISE EXCEPTION 'Unrecognized newer workflow migration'; END $$;
\endif
SQL
test -d versions
last=3
for file in $(find versions -name 'V*.sql' -type f | sort -V); do
    echo "$file" | grep -Eq '^versions/V[1-9][0-9]*__[a-z0-9_]+\.sql$' || exit 1
    version=$(basename "$file" | cut -d_ -f1 | cut -c2-)
    test "$version" -eq "$((last+1))" || { echo "Unexpected version $file" >&2; exit 1; }
    last=$version
    sum=$(shasum -a 256 "$file" | cut -d' ' -f1)
    test "${#sum}" = 64
    printf "\\\\set v %s\n\\\\set checksum '%s'\n\\\\set script %s\n\\\\i apply.sql\n" "$version" "$sum" "$file" >> "$plan"
done
psql -X -v ON_ERROR_STOP=1 -v digest="$digest" -v digest3="$digest3" -v last="$last" -f "$plan"
