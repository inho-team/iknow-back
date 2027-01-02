#!/bin/sh
set -eu
cd "$(dirname "$0")"
v=$(sed -n 's/^version=//p' gradle.properties)
test -n "$v"
grep -Fx "iknowStandardVersion=$v" example/gradle.properties
base=build/repository/run/iknow/back
for name in bom java-conventions actuator audit clock idempotency optimistic-lock pagination search security-headers soft-delete tenant web-mvc webflux; do
  test -s "$base/iknow-back-$name/$v/iknow-back-$name-$v.pom"
done
test -s "$base/java-conventions/run.iknow.back.java-conventions.gradle.plugin/$v/run.iknow.back.java-conventions.gradle.plugin-$v.pom"
