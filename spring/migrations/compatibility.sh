#!/bin/sh
set -eu
case "$PGDATABASE" in *_test) ;; *) exit 1;; esac
root=$(pwd)
scratch=$(mktemp -d)
schema="compat_$(openssl rand -hex 8)"
sql() { psql -X -v ON_ERROR_STOP=1 "$@"; }
trap 'rm -rf "$scratch"; sql -c "DROP SCHEMA IF EXISTS $schema CASCADE"' EXIT
export PGOPTIONS="-c search_path=$schema"
cp -R fixtures/migration/spring "$scratch/"
# Keep the old plugin and BOM isolated from the current candidate repository.
previous="$scratch/previous"
mkdir "$previous"
while read -r digest path; do
    case "$path" in
        run/iknow/back/*/1.2.0/*-sources.jar|run/iknow/back/*/1.2.0/*-javadoc.jar) continue ;;
        run/iknow/back/*/1.2.0/*) ;;
        *) exit 1 ;;
    esac
    mkdir -p "$previous/$(dirname "$path")"
    curl -fsS --retry 3 "https://repo.maven.apache.org/maven2/$path" -o "$previous/$path"
    printf '%s  %s\n' "$digest" "$previous/$path" | shasum -a 256 -c -
done < spring/SHA256SUMS-1.2.0
# Keep the previous application and assertions intact. Its expired placeholder can
# be removed by the scheduler before the login lock rehearsal even starts.
old_test="$scratch/spring/example/core/application/src/reportsTest/java/example/WorkflowTest.java"
sed 's/VALUES (?,0,0)", bucket);/VALUES (?,0,?)", bucket, Long.MAX_VALUE);/' "$old_test" > "$scratch/fixture"
mv "$scratch/fixture" "$old_test"
mkdir "$scratch/current"
tar --exclude=build --exclude=.gradle -cf "$scratch/new.tar" spring/example spring/contract
tar xf "$scratch/new.tar" -C "$scratch/current"
for example in "$scratch/spring/example" "$scratch/current/spring/example"; do
    repository="$root/spring/build/repository"
    if [ "$example" = "$scratch/spring/example" ]; then
        repository="$previous"
    fi
    sql -c "CREATE SCHEMA $schema"
    sql -f spring/example/core/application/src/storage/resources/schema.sql
    ./spring/migrations/migrate.sh
    # Reuse the original WorkflowTest without replacing any assertions or its application.
    runner="$example/core/application/src/reportsTest/java/example/UpgradeSmokeTest.java"
    test ! -e "$runner"
    cp spring/migrations/UpgradeSmokeTest.java "$runner"
    UPGRADE_SCHEMA="$schema" SPRING_SQL_INIT_MODE=never ./spring/gradlew -p "$example" \
        "-PiknowRepository=file://$repository" -Pstorage=mybatis \
        :core:application:test --tests example.UpgradeSmokeTest.migrated --rerun-tasks
    rm "$runner"
    sql -c "DROP SCHEMA $schema CASCADE"
done
