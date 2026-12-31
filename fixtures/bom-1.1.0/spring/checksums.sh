#!/bin/sh
set -eu
cd "$(dirname "$0")/build/repository"
find run/iknow/back -type f \( -name '*.jar' -o -name '*.pom' -o -name '*.module' \) |
    LC_ALL=C sort | while IFS= read -r artifact; do shasum -a 256 "$artifact" || exit 1; done
