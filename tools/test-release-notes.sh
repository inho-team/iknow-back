#!/usr/bin/env bash
set -euo pipefail
version=$(sed -n 's/^version=//p' spring/gradle.properties)
out=$(mktemp -d)
trap 'rm -rf "$out"' EXIT
sha=fixture
tag="spring-$version"
git() { echo 'fixture commit'; }
export -f git
bash tools/release-notes.sh "$version" '' > "$out/CHANGELOG.md"
head -c "$(wc -c < "docs/upgrading/$version.md")" "$out/CHANGELOG.md" | cmp - "docs/upgrading/$version.md"
grep -Fx 'fixture commit' "$out/CHANGELOG.md"
grep -Fx 'tag="spring-$version"' tools/release.sh
grep -F 'gh release create "$tag" --target "$sha" --notes-file "$out/CHANGELOG.md"' tools/release.sh
echo "Mock notes for $tag at $sha passed"
