#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
p=app/src/main/java/org/still/companion
kotlinc "$p/Domain.kt" "$p/DashboardSnapshot.kt" "$p/SleepAccounting.kt" "$p/Timeline.kt" "$p/HealthExport.kt" "$p/DeviceLifecycle.kt" "$p/WatchSettings.kt" "$p/WorkoutTimeline.kt" "$p/NightVitals.kt" still-tests/DashboardChecks.kt -include-runtime -d "$tmp/checks.jar"
java -jar "$tmp/checks.jar" "$tmp"
node still-tests/test-dashboard-wire.mjs "$tmp"
