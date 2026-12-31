#!/bin/sh
set -eu
if [ "$(uname -s)" != Linux ]; then
    echo 'SKIP SIGTERM rehearsal: Linux required'
    exit 0
fi
scratch=$(mktemp -d)
trap 'rm -rf "$scratch"' EXIT
unzip -p "$1" 'BOOT-INF/lib/postgresql-*.jar' > "$scratch/postgresql.jar"
java -cp "$scratch/postgresql.jar" tools/Shutdown.java "$1"
