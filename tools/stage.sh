#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
url=${NEXUS_CANDIDATE_URL:?Set a dedicated candidate repository}
[[ $url == https://* || $url == http://127.0.0.1:* ]]
[[ ${url%/} != "${NEXUS_RELEASE_URL:-}" && "${url%/}/" != "${NEXUS_RELEASE_URL:-}" ]]
export NEXUS_RELEASE_URL="$url"
./spring/gradlew --no-daemon -p spring publishAllPublicationsToNexusRepository
export ORG_GRADLE_PROJECT_iknowUsername="${ORG_GRADLE_PROJECT_nexusUsername:?}"
export ORG_GRADLE_PROJECT_iknowPassword="${ORG_GRADLE_PROJECT_nexusPassword:?}"
./spring/gradlew --no-daemon --rerun-tasks --refresh-dependencies -p spring/example "-PiknowRepository=$url" \
  -Pstorage=mybatis -PwithActuator=true :core:application:bootJar :core:application:test
