#!/usr/bin/env bash
# SPDX-License-Identifier: AGPL-3.0-or-later
set -euo pipefail

if (( $# != 2 )); then
    echo 'Usage: package-release-source.sh RELEASE_TAG NEW_SOURCE_ARCHIVE' >&2
    exit 2
fi

tag="$1"
output="$2"
if [[ ! "$tag" =~ ^still-v[0-9][0-9A-Za-z.-]*$ || -e "$output" ]]; then
    echo 'Use a still-v version tag and a new archive path.' >&2
    exit 1
fi

scratch=$(mktemp -d)
trap 'rm -rf -- "$scratch"' EXIT
repo=$(git rev-parse --show-toplevel)
git -C "$repo" archive --format=tar --prefix="$tag/" HEAD | tar -xf - -C "$scratch"

# This verified release archive preserves the upstream sources pinned for this fork.
# Fossil HR 0734e0edd59242e2e5a7a5eaf265fef8c01d930d
# JerryScript e8bc7a2b93a6edfa463458c8bb69fac2a36feb9e
# Mapsforge 0.30.0 at 54e8654f0472f7101428e500d91e60e26eceab66
base_tag=still-v5.8.4
base_sha256=88f367d1755e6ed3e7a0b1910d7d384ec2124412605d677eb6854719f3de787f
base_archive="$scratch/$base_tag-source.tar.gz"
printf 'Fetching pinned upstream sources from %s.\n' "$base_tag"
curl --fail --silent --show-error --location --retry 2 --connect-timeout 15 --max-time 120 \
    "https://github.com/martinkosch/still./releases/download/$base_tag/$base_tag-source.tar.gz" \
    --output "$base_archive"
printf '%s  %s\n' "$base_sha256" "$base_archive" | sha256sum --check

tar -xzf "$base_archive" --strip-components=2 -C "$scratch/$tag/external" -- \
    "$base_tag/external/fossil-hr-gbapps" \
    "$base_tag/external/jerryscript" \
    "$base_tag/external/mapsforge"

tar -czf "$scratch/source.tar.gz" -C "$scratch" "$tag"
mv -- "$scratch/source.tar.gz" "$output"
