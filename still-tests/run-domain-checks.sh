#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
kotlinc app/src/main/java/org/still/companion/Domain.kt app/src/main/java/org/still/companion/ActivityNotificationData.kt app/src/main/java/org/still/companion/NightVitals.kt app/src/main/java/org/still/companion/EvidenceReferences.kt app/src/main/java/org/still/companion/DeviceLifecycle.kt app/src/main/java/org/still/companion/Timeline.kt app/src/main/java/org/still/companion/WorkoutTimeline.kt app/src/main/java/org/still/companion/SleepAccounting.kt app/src/main/java/org/still/companion/WatchSettings.kt app/src/main/java/org/still/companion/DashboardLayout.kt app/src/main/java/org/still/companion/HealthExport.kt still-tests/DomainChecks.kt -include-runtime -d "$tmp/checks.jar"
java -jar "$tmp/checks.jar" "$tmp"
python3 still-tests/check-export-fixtures.py "$tmp"
