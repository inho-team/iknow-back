#!/bin/sh
set -eu
cd "$(dirname "$0")"
v=$(sed -n 's/^version=//p' gradle.properties)
test -n "$v"
grep -Fx "iknowStandardVersion=$v" example/gradle.properties
python3 -B ../tools/test_license.py
python3 -B ../tools/central.py check "$v"
