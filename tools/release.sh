#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
version=$(sed -n 's/^version=//p' spring/gradle.properties)
[[ $version =~ ^[0-9]+\.[0-9]+\.[0-9]+$ && "$version" == "${1:?version}" ]]
sha=$(git rev-parse HEAD)
tag="spring-$version"
front=${2:?frontend checkout}
front=$(cd "$front" && pwd -P)
fixture="spring-workflows-$sha"
jar="$(pwd -P)/spring/example/core/application/build/libs/application.jar"
out="$(pwd -P)/spring/build/release/$version"
mkdir -p "$out"
if [[ ${PUBLISH:-false} == true ]]; then
  [[ $sha == "$GITHUB_SHA" && $GITHUB_REF == refs/heads/main ]]
  [[ $NEXUS_CANDIDATE_URL == https://* && $NEXUS_RELEASE_URL == https://* && -n $FRONT_TOKEN && -n $GH_TOKEN ]]
  [[ -z $(git status --porcelain) && -z $(git -C "$front" status --porcelain) ]]
  [[ $(gh api repos/inho-team/iknow-back/commits/main --jq .sha) == "$sha" ]]
  [[ $(GH_TOKEN=$FRONT_TOKEN gh api repos/inho-team/iknow-front --jq .private) == true ]]
  [[ $(GH_TOKEN=$FRONT_TOKEN gh api repos/inho-team/iknow-front/commits/main --jq .sha) == "$(git -C "$front" rev-parse HEAD)" ]]
  if git rev-parse -q --verify "refs/tags/$tag"; then exit 1; fi
fi
./spring/gradlew --no-daemon -p spring check publishAllPublicationsToCandidateRepository
./spring/test-candidate.sh
./spring/checksums.sh > "$out/SHA256SUMS"
if [[ ${PUBLISH:-false} == true ]]; then
  ./tools/stage.sh
else
  ./spring/gradlew --no-daemon -p spring/example "-PiknowRepository=$(pwd -P)/spring/build/repository" \
    -Pstorage=mybatis -PwithActuator=true :core:application:bootJar :core:application:test
fi
digest=$(shasum -a 256 "$jar" | cut -d' ' -f1)
printf '%s  application.jar\n' "$digest" > "$out/fixture.sha256"
previous=$(git describe --tags --match 'spring-[0-9]*' --abbrev=0 HEAD 2>/dev/null || true)
bash tools/release-notes.sh "$version" "$previous" > "$out/CHANGELOG.md"
(
  cd "$front"
  unset GH_TOKEN FRONT_TOKEN ORG_GRADLE_PROJECT_nexusUsername ORG_GRADLE_PROJECT_nexusPassword
  pnpm install --frozen-lockfile
  pnpm check
  TEST_WORKFLOWS=1 TEST_WORKFLOW_LOAD=1 SPRING_BOOT_JAR="$jar" pnpm test:spring
)
python3 tools/pin.py "$front/.github/workflows/check.yml" "$sha" "$digest" > "$out/check.yml"
[[ ${PUBLISH:-false} == true ]] || exit 0
./spring/gradlew --no-daemon -p spring publishAllPublicationsToNexusRepository
# GitHub creates the absent spring-<version> tag at this verified SHA.
gh release create "$tag" --target "$sha" --notes-file "$out/CHANGELOG.md" "$out/SHA256SUMS" "$out/fixture.sha256"
cd "$front"
export GH_TOKEN="$FRONT_TOKEN"
gh release create "$fixture" --repo inho-team/iknow-front --prerelease --latest=false --target "$(git rev-parse HEAD)" --notes "$sha $digest" "$jar"
branch="chore/$fixture"
git switch -c "$branch"
cp "$out/check.yml" .github/workflows/check.yml
git add .github/workflows/check.yml
git -c user.email=41898282+github-actions[bot]@users.noreply.github.com -c user.name=github-actions commit -m "ci: update Spring fixture to $sha"
export HOME="$RUNNER_TEMP/release-home"
mkdir -p "$HOME"
gh auth setup-git
git push origin "$branch"
gh pr create -R inho-team/iknow-front --base main --head "$branch" --title "Update Spring fixture to $tag" --body "$sha $digest"
