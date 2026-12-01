#!/usr/bin/env bash
# Source this file from build/verification scripts. No downloads or license acceptance.
find_sdk() {
    local sdk="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
    if [[ -z "$sdk" || ! -d "$sdk" ]]; then
        echo 'Android SDK not found. Set ANDROID_HOME (or ANDROID_SDK_ROOT).' >&2
        return 1
    fi
    printf '%s\n' "$sdk"
}
find_sdk_tool() {
    local sdk="$1" tool="$2" p
    if [[ "$tool" == apkanalyzer ]]; then
        for p in "$sdk"/cmdline-tools/latest/bin/"$tool" "$sdk"/cmdline-tools/*/bin/"$tool"; do
            if [[ -x "$p" ]]; then printf '%s\n' "$p"; return 0; fi
        done
    else
        # Explicit SDK_BUILD_TOOLS_VERSION can pin a specific installed toolset.
        if [[ -n "${SDK_BUILD_TOOLS_VERSION:-}" ]]; then
            p="$sdk/build-tools/$SDK_BUILD_TOOLS_VERSION/$tool"
            if [[ -x "$p" ]]; then printf '%s\n' "$p"; return 0; fi
            echo "Missing $p" >&2; return 1
        fi
        while IFS= read -r p; do
            if [[ -x "$p" ]]; then printf '%s\n' "$p"; return 0; fi
        done < <(printf '%s\n' "$sdk"/build-tools/*/"$tool" | sort -Vr)
    fi
    echo "Missing Android SDK tool: $tool" >&2
    return 1
}
