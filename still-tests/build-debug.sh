#!/usr/bin/env bash
# Build only the private mainline debug variant and inspect the resulting APK.
set -euo pipefail
cd "$(dirname "$0")/.."
bash still-tests/preflight.sh
bash gradlew :app:assembleMainlineDebug --stacktrace
apk_dir=app/build/outputs/apk/mainline/debug
shopt -s nullglob
apks=("$apk_dir"/*.apk)
if (( ${#apks[@]} != 1 )); then echo 'Expected exactly one mainline debug APK; inspect output directory.' >&2; exit 1; fi
report="${STILL_REPORT_DIR:-app/build/still-verification/debug-$(date -u +%Y%m%dT%H%M%SZ)}"
bash still-tests/verify-apk.sh debug "${apks[0]}" "$report"
printf 'Verified debug APK: %s\nEvidence: %s\n' "${apks[0]}" "$report"
