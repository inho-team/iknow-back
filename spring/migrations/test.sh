#!/bin/sh
set -eu
cd "$(dirname "$0")"
: "${PGDATABASE:?Provide an isolated test database}"
case "$PGDATABASE" in *_test) ;; *) echo "Use a database ending in _test" >&2; exit 1;; esac
schema="workflow_test_$(openssl rand -hex 10)"
sql() { psql -X -v ON_ERROR_STOP=1 "$@"; }
sql -c "CREATE SCHEMA $schema"
scratch=$(mktemp -d)
trap 'rm -rf "$scratch"; sql -c "DROP SCHEMA $schema CASCADE"' EXIT
export PGOPTIONS="-c search_path=$schema"
sql -f ../example/core/application/src/storage/resources/schema.sql
sql -c "INSERT INTO example_note (id, topic, created_by, created_at, updated_by, updated_at)
        VALUES (1, 'existing', 'writer', CURRENT_TIMESTAMP, 'writer', CURRENT_TIMESTAMP)"
sql -c "INSERT INTO workflow_item VALUES ('n','alice','note','k','first','edited',2);
        INSERT INTO workflow_token VALUES ('test','alice',CURRENT_TIMESTAMP);
        CREATE TABLE workflow_report (conflict int)"
test -x ./migrate.sh
if ./migrate.sh; then echo 'Migration should fail on conflicting table' >&2; exit 1; fi
test "$(sql -Atc "SELECT to_regclass('workflow_account') IS NULL")" = t
sql -c "DROP TABLE workflow_report"
# Install the actual v3 runner and preserve its digests before testing an upgrade.
resources=../example/core/application/src/storage/resources
digest=$(shasum -a 256 "$resources/schema.sql" "$resources/workflows-v2.sql" | shasum -a 256 | cut -d' ' -f1)
digest3=$(shasum -a 256 "$resources/workflows-v3.sql" | cut -d' ' -f1)
sql -v digest="$digest" -v digest3="$digest3" -f migrate.sql
test "$(sql -Atc 'SELECT count(*) FROM workflow_migration')" = 2
versions=$(find versions -name 'V*.sql' | wc -l)
# Use an isolated future version even when no new production DDL is pending.
mkdir -p "$scratch/migrations/versions"
cp migrate.sh migrate.sql apply.sql "$scratch/migrations/"
ln -s "$PWD/../example" "$scratch/example"
find versions -name 'V*.sql' -exec cp {} "$scratch/migrations/versions/" \;
probe="$scratch/migrations/versions/V$((4+versions))__probe.sql"
echo 'CREATE INDEX CONCURRENTLY workflow_probe ON workflow_item(revision);' > "$probe"
# A live writer must be able to commit while CREATE INDEX waits for its snapshot.
sql -c "BEGIN; UPDATE workflow_item SET revision=revision WHERE id='n'; SELECT pg_sleep(3); COMMIT" &
writer=$!
sleep 0.3
"$scratch/migrations/migrate.sh" &
migrator=$!
tries=0
until test "$(sql -Atc "SELECT count(*) FROM pg_stat_progress_create_index WHERE relid IN (SELECT oid FROM pg_class WHERE relnamespace=current_schema()::regnamespace)")" -gt 0; do
    tries=$((tries+1))
    test "$tries" -lt 40 || exit 1
    sleep 0.05
done
sql -c "SET lock_timeout='1s'; INSERT INTO workflow_item(id,owner_id,kind,request_key,original_value,current_value)
        VALUES ('during','alice','note','concurrent','ok','ok')"
wait "$writer"
wait "$migrator"
test "$(sql -Atc "SELECT current_value FROM workflow_item WHERE id='during'")" = ok
"$scratch/migrations/migrate.sh"
echo '-- invalid checksum' >> "$probe"
if "$scratch/migrations/migrate.sh"; then echo "Expected version drift" >&2; exit 1; fi
sql -c "DROP INDEX workflow_probe; DELETE FROM workflow_migration WHERE version=$((4+versions))"
./migrate.sh
./migrate.sh
test "$(sql -Atc "SELECT current_value FROM workflow_item WHERE id='n' AND revision=2")" = edited
test "$(sql -Atc "SELECT owner_id FROM workflow_token WHERE token_hash='test'")" = alice
test "$(sql -Atc 'SELECT count(*) FROM workflow_migration')" = "$((versions+2))"
test "$(sql -Atc "SELECT deleted FROM example_note WHERE id=1 AND topic='existing' AND version=0")" = f
test "$(sql -Atc "SELECT to_regclass('workflow_report') IS NOT NULL")" = t
test "$(sql -Atc "SELECT count(*) FROM iknow_idempotency")" = 0
dump_schema() {
    pg_dump -d "$PGDATABASE" -n "$schema" --schema-only --no-owner --no-privileges \
        -T "$schema.workflow_migration" > "$scratch/schema.raw"
    sed -E '/^\\(un)?restrict /d' "$scratch/schema.raw" > "$1"
}
dump_schema "$scratch/upgraded"
sql -c "INSERT INTO example_tenant_note (tenant_id,id,topic,created_by,updated_by)
 VALUES ('00000000-0000-0000-0000-000000000001',1,'one','alice','alice'),
        ('00000000-0000-0000-0000-000000000002',1,'two','alice','alice')"
./migrate.sh
test "$(sql -Atc 'SELECT count(*) FROM example_tenant_note WHERE id=1 AND version=0 AND NOT deleted')" = 2
# Restore only the random schema allocated for this run.
sql -c "INSERT INTO workflow_item VALUES ('held','alice','job','j','n','failed',1,CURRENT_TIMESTAMP,true)"
pg_dump -d "$PGDATABASE" -Fc -n "$schema" --no-owner --no-privileges > "$scratch/data.dump"
sql -c "DROP SCHEMA $schema CASCADE"
pg_restore --exit-on-error --single-transaction --no-owner --no-privileges -d "$PGDATABASE" < "$scratch/data.dump"
test "$(sql -Atc 'SELECT count(DISTINCT tenant_id) FROM example_tenant_note WHERE id=1')" = 2
test "$(sql -Atc "SELECT retention_hold FROM workflow_item WHERE id='held'")" = t
test "$(sql -Atc "SELECT current_value FROM workflow_item WHERE id='n'")" = edited
sql -c "UPDATE workflow_migration SET digest='unexpected' WHERE version=3"
if ./migrate.sh; then echo 'Migration should reject altered history' >&2; exit 1; fi
sql -c "DROP SCHEMA $schema CASCADE; CREATE SCHEMA $schema"
./migrate.sh
test "$(sql -Atc 'SELECT count(*) FROM workflow_account')" = 0
test "$(sql -Atc 'SELECT count(*) FROM workflow_item')" = 0
echo "Fresh install, rollback, upgrade, replay, drift detection and preservation passed."

sql -c "DROP SCHEMA $schema CASCADE; CREATE SCHEMA $schema"
locations=$(sed -n 's/^spring.sql.init.schema-locations=//p' "$resources/storage.properties" | tr ',' ' ')
for location in $locations; do sql -f "$resources/$(echo "$location" | cut -d: -f2)"; done
dump_schema "$scratch/fresh"
diff -u "$scratch/upgraded" "$scratch/fresh"
echo "Fresh and migrated schemas match; concurrent write, v3 history and drift checks passed."

sql -Atc "SELECT indexname FROM pg_indexes WHERE schemaname=current_schema()" > "$scratch/indexes"
grep -Fx workflow_org_admin "$scratch/indexes"
grep -Fx workflow_member_account "$scratch/indexes"
sql -Atc "SET enable_seqscan=off; EXPLAIN
 SELECT id,name,'admin' AS role FROM workflow_org WHERE admin_id='a'
 UNION ALL SELECT o.id,o.name,m.access_level FROM workflow_member m JOIN workflow_org o ON o.id=m.org_id
 WHERE m.account_id='a' AND o.admin_id<>'a' ORDER BY id" > "$scratch/plan"
grep workflow_org_admin "$scratch/plan"
grep workflow_member_account "$scratch/plan"
