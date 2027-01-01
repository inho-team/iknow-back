#!/bin/sh
set -eu
if [ "$(uname -s)" != Linux ]; then echo 'SKIP SIGTERM rehearsal: Linux CI only'; fi

root=$(CDPATH='' cd "$(dirname "$0")" && pwd)
repository=${1:-"$root/build/repository"}
boot_version=${2:-4.1.1}
scratch=$(mktemp -d)
trap 'rm -rf "$scratch"' EXIT
mkdir "$scratch/example" "$scratch/contract"
cp "$root/contract/openapi.json" "$scratch/contract/"
tar -C "$root/example" --exclude=build --exclude=.gradle -cf "$scratch/example.tar" .
tar -C "$scratch/example" -xf "$scratch/example.tar"
export GRADLE_USER_HOME="$scratch/gradle-home"
"$root/gradlew" --no-daemon --no-build-cache -p "$scratch/example" \
    "-PiknowRepository=$repository" "-PbootVersion=$boot_version" \
    -Pstorage=mybatis spotlessCheck checkstyleMain

echo "Verifying the WebFlux consumer (Spring Boot $boot_version)"
mkdir "$scratch/example-webflux"
tar -C "$root/example-webflux" --exclude=build --exclude=.gradle -cf "$scratch/example-webflux.tar" .
tar -C "$scratch/example-webflux" -xf "$scratch/example-webflux.tar"
standard_version=$(sed -n 's/^iknowStandardVersion=//p' "$root/example/gradle.properties")
"$root/gradlew" --no-daemon --no-build-cache -p "$scratch/example-webflux" \
    "-PiknowRepository=$repository" "-PbootVersion=$boot_version" \
    "-PiknowStandardVersion=$standard_version" bootJar test

for storage in none jdbc mybatis jpa; do
    for with_actuator in false true; do
        echo "Verifying storage=$storage withActuator=$with_actuator (Spring Boot $boot_version)"
        "$root/gradlew" --no-daemon --no-build-cache -p "$scratch/example" \
            "-PiknowRepository=$repository" "-PbootVersion=$boot_version" \
            "-Pstorage=$storage" "-PwithActuator=$with_actuator" \
            :core:application:bootJar :core:application:test
    done
done

verify_selection() {
    echo "Verifying $* (Spring Boot $boot_version)"
    "$root/gradlew" --no-daemon --no-build-cache -p "$scratch/example" \
        "-PiknowRepository=$repository" "-PbootVersion=$boot_version" "$@" \
        :core:application:bootJar :core:application:test
}

verify_selection -Pstorage=mybatis -PwithReports=false
verify_selection -Pstorage=jpa -PwithNotes=false
verify_selection -Pstorage=jdbc -PwithNotes=false
verify_selection -Pstorage=mybatis -PwithAccounts=false
verify_selection -Pstorage=jpa -PwithOrganizations=false
verify_selection -Pstorage=mybatis -PwithAccounts=false -PwithOrganizations=false -PwithNotes=false -PwithReports=false
