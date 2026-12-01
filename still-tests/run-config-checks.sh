#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
javac --release 17 -d "$tmp" app/src/main/java/org/still/companion/StillConfigRequests.java still-tests/ConfigRequestChecks.java
java -cp "$tmp" ConfigRequestChecks
