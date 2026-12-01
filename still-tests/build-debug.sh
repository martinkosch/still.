#!/usr/bin/env bash
# Build only the private mainline variant and fail closed if APK manifest verification fails.
set -euo pipefail
cd "$(dirname "$0")/.."
sdk="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
if [[ -z "$sdk" || ! -d "$sdk" ]]; then
    echo 'Set ANDROID_HOME to your installed Android SDK before running this script.' >&2
    exit 1
fi
command -v java >/dev/null || { echo 'JDK required (see still-docs/START-HERE.md).' >&2; exit 1; }
command -v python3 >/dev/null || { echo 'Python 3 required for the manifest check.' >&2; exit 1; }
analyzer="$(command -v apkanalyzer || true)"
if [[ -z "$analyzer" && -x "$sdk/cmdline-tools/latest/bin/apkanalyzer" ]]; then analyzer="$sdk/cmdline-tools/latest/bin/apkanalyzer"; fi
if [[ -z "$analyzer" ]]; then
    echo 'Install Android SDK command-line tools and add apkanalyzer to PATH.' >&2
    exit 1
fi
bash gradlew :app:assembleMainlineDebug --stacktrace
apk_dir=app/build/outputs/apk/mainline/debug
shopt -s nullglob
apks=("$apk_dir"/*.apk)
if (( ${#apks[@]} != 1 )); then echo 'Expected exactly one mainline debug APK; inspect output directory.' >&2; exit 1; fi
manifest="$(mktemp)"
trap 'rm -f "$manifest"' EXIT
"$analyzer" manifest print "${apks[0]}" > "$manifest"
python3 still-tests/check-apk-manifest.py "$manifest"
printf 'Verified manifest of debug APK: %s\n' "${apks[0]}"
