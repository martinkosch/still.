#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
javac -d "$tmp" app/src/main/java/nodomain/freeyourgadget/gadgetbridge/externalevents/WeatherPayloadLimits.java app/src/main/java/nodomain/freeyourgadget/gadgetbridge/externalevents/WeatherPayloadValidation.java still-tests/WeatherPayloadChecks.java
java -cp "$tmp" WeatherPayloadChecks
