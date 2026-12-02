#!/usr/bin/env bash
# Check the pinned project's prerequisites without changing the machine.
set -euo pipefail
cd "$(dirname "$0")/.."
source still-tests/sdk-tools.sh
fail=0
for tool in java python3; do
    if ! command -v "$tool" >/dev/null; then echo "MISSING: $tool"; fail=1; fi
done
if command -v java >/dev/null; then
    # JVM environment options can print a banner before the version line.
    java_version=$(java -version 2>&1)
    echo "$java_version"
    if [[ "$java_version" != *'version "21.'* && "$java_version" != *'version "21"'* ]]; then
        echo 'MISSING: use JDK 21 (set JAVA_HOME and PATH).'; fail=1
    fi
fi
if sdk=$(find_sdk); then
    printf 'Android SDK: %s\n' "$sdk"
    if [[ ! -f "$sdk/platforms/android-37.0/android.jar" && ! -f "$sdk/platforms/android-37/android.jar" ]]; then
        echo 'MISSING: platforms;android-37.0'; fail=1
    fi
    for tool in apkanalyzer apksigner zipalign; do
        if path=$(find_sdk_tool "$sdk" "$tool"); then printf '%s: %s\n' "$tool" "$path"; else fail=1; fi
    done
else fail=1; fi
printf 'Pinned wrapper: '; grep '^distributionUrl=' gradle/wrapper/gradle-wrapper.properties
if [[ ! -f gradle/wrapper/gradle-wrapper.jar ]]; then echo 'MISSING: Gradle wrapper JAR'; fail=1; fi
if [[ ! -d .git ]]; then echo 'NOTE: archive has no upstream Git history; build metadata may use fallback values.'; fi
for dir in external/jerryscript external/fossil-hr-gbapps; do
    if [[ -d "$dir" && -z "$(ls -A "$dir")" ]]; then echo "NOTE: empty upstream submodule $dir; obtain pinned checkout if needed."; fi
done
if (( fail )); then echo 'BLOCKED: install missing prerequisites. No build was attempted.'; exit 1; fi
echo 'PASS: local prerequisites found. Gradle dependency resolution and compilation still need to run.'
