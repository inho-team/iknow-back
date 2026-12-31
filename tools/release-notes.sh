#!/usr/bin/env bash
set -euo pipefail
version=$1
previous=$2
cat "docs/upgrading/$version.md"
printf '\n## Commits\n\n'
git log --no-merges --format='- %s (%h)' "${previous:+$previous..}HEAD" -- spring
