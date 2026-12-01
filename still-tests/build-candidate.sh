#!/usr/bin/env bash
# Release candidate compilation; intentionally no private signing keys used here.
set -euo pipefail
cd "$(dirname "$0")/.."
bash still-tests/preflight.sh
# Unit/lint failures must remain failures. Do not ignore or silently update lint baseline.
bash gradlew :app:testMainlineDebugUnitTest :app:lintMainlineDebug --stacktrace
bash still-tests/build-debug.sh
bash gradlew :app:assembleMainlineRelease --stacktrace
shopt -s nullglob
apks=(app/build/outputs/apk/mainline/release/*-unsigned.apk)
if (( ${#apks[@]} != 1 )); then
    echo 'Expected exactly one unsigned release APK; inspect outputs and signing configuration.' >&2; exit 1
fi
printf 'Candidate compilation succeeded. Unsigned release: %s\n' "${apks[0]}"
printf 'Not a verified release; sign locally and run verify-apk.sh release.\n'
