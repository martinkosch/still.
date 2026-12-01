#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
kotlinc app/src/main/java/org/still/companion/Domain.kt app/src/main/java/org/still/companion/WatchSettings.kt still-tests/DomainChecks.kt -include-runtime -d "$tmp/checks.jar"
java -jar "$tmp/checks.jar"
