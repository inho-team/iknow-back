#!/bin/sh
set -eu
cd "$(dirname "$0")"
version=${1:-$(sed -n 's/^version=//p' gradle.properties)}
cd build/repository
artifacts=$(find run/iknow/back -type f -path "*/$version/*" \( -name '*.jar' -o -name '*.pom' -o -name '*.module' \))
if [ -z "$artifacts" ]; then
    printf 'No Maven candidate artifacts found for version %s\n' "$version" >&2
    exit 1
fi
printf '%s\n' "$artifacts" | LC_ALL=C sort |
    while IFS= read -r artifact; do shasum -a 256 "$artifact" || exit 1; done
