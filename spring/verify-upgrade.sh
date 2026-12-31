#!/usr/bin/env bash
set -euo pipefail
root=$(cd "$(dirname "$0")/.." && pwd)
cd "$root"
previous=${1:?previous version}
candidate=${2:?candidate repository}
version=$(sed -n 's/^version=//p' spring/gradle.properties)

scratch=$(mktemp -d)
trap 'rm -rf "$scratch"' EXIT
if [[ "$previous" == 1.1.0 ]]; then
    cp -R fixtures/bom-1.1.0/spring "$scratch/"
else
    source_commit=$(cat "spring/api/$previous.commit")
    git archive "$source_commit" spring > "$scratch/source.tar"
    tar xf "$scratch/source.tar" -C "$scratch"
fi
old="$scratch/spring"
grep -Fx "version=$previous" "$old/gradle.properties"
./spring/gradlew -p "$old" publishAllPublicationsToCandidateRepository
"${PYTHON:-python3}" -B tools/api.py reproduce "$old/build/repository" "$previous"
consumer="$old/example"
build() {
    ./spring/gradlew -p "$consumer" "-PiknowRepository=$1" -PwithActuator=true \
        :core:application:clean :core:application:bootJar :core:application:test
}
if command -v cygpath >/dev/null; then
    build "file:///$(cygpath -m "$old/build/repository")"
else
    build "file://$old/build/repository"
fi
"${PYTHON:-python3}" - "$consumer/core/application/build.gradle" "$previous" "$version" <<'PY'
from pathlib import Path
import sys
p = Path(sys.argv[1])
before, after = ("run.iknow.back:iknow-back-bom:" + version for version in sys.argv[2:])
text = p.read_text()
if text.count(before) != 1:
    raise SystemExit("Expected one pinned BOM coordinate")
p.write_text(text.replace(before, after))
PY
build "$candidate"
echo "Consumer $previous -> $version passed without source changes"
