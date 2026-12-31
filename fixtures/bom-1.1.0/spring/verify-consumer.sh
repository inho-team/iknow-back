#!/bin/sh
set -eu

root=$(CDPATH='' cd "$(dirname "$0")" && pwd)
repository=${1:-"file://$root/build/repository"}
boot_version=${2:-4.1.1}
scratch=$(mktemp -d)
trap 'rm -rf "$scratch"' EXIT
mkdir "$scratch/example"
tar -C "$root/example" --exclude=build --exclude=.gradle -cf "$scratch/example.tar" .
tar -C "$scratch/example" -xf "$scratch/example.tar"
export GRADLE_USER_HOME="$scratch/gradle-home"
for storage in none mybatis jpa; do
    for with_actuator in false true; do
        echo "Verifying storage=$storage withActuator=$with_actuator (Spring Boot $boot_version)"
        "$root/gradlew" --no-daemon --no-build-cache -p "$scratch/example" \
            "-PiknowRepository=$repository" "-PbootVersion=$boot_version" \
            "-Pstorage=$storage" "-PwithActuator=$with_actuator" \
            :core:application:bootJar :core:application:test
    done
done
