#!/usr/bin/env bash
# SPDX-License-Identifier: AGPL-3.0-or-later
set -euo pipefail

if (( $# == 0 )); then
    echo 'Usage: retry-build-downloads.sh COMMAND [ARGUMENTS...]' >&2
    exit 2
fi

log=$(mktemp)
trap 'rm -f -- "$log"' EXIT

for delay in 30 60 0; do
    if "$@" 2>&1 | tee "$log"; then
        exit 0
    else
        status=$?
    fi

    if (( delay == 0 )); then
        exit "$status"
    fi

    # Gradle reports HTTP 429 directly. Its test summary shows Robolectric's
    # download exceptions as a fetcher stack frame followed by an HTTP I/O error.
    if grep -Eq 'Received status code 429 from server|HTTP response code: 429 for URL' "$log" ||
        { grep -q 'at MavenArtifactFetcher.java:' "$log" &&
            grep -q 'Caused by: java.io.IOException at HttpURLConnection.java:' "$log"; }; then
        printf 'Dependency download failed. Retrying in %s seconds with the current cache.\n' "$delay" >&2
        sleep "$delay"
    else
        exit "$status"
    fi
done
