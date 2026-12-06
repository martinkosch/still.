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

# The ZIP imported into this fork omitted the Git submodules. These are the
# gitlinks from Gadgetbridge e5507037086e5dd7388a47f731f8ed80f03a1823.
source_dir="$scratch/$tag/external"
fetch_source() {
    local directory="$1" url="$2"
    curl --fail --silent --show-error --location --retry 3 --connect-timeout 15 --max-time 120 \
        "$url" --output "$scratch/submodule.tar.gz"
    mkdir -p "$source_dir/$directory"
    tar -xzf "$scratch/submodule.tar.gz" --strip-components=1 -C "$source_dir/$directory"
}
fetch_source fossil-hr-gbapps \
    https://codeberg.org/Freeyourgadget/fossil-hr-gbapps/archive/0734e0edd59242e2e5a7a5eaf265fef8c01d930d.tar.gz
fetch_source jerryscript \
    https://codeload.github.com/jerryscript-project/jerryscript/tar.gz/e8bc7a2b93a6edfa463458c8bb69fac2a36feb9e
# Mapsforge 0.30.0 is the LGPL dependency pinned in gradle/libs.versions.toml.
fetch_source mapsforge \
    https://codeload.github.com/mapsforge/mapsforge/tar.gz/54e8654f0472f7101428e500d91e60e26eceab66

tar -czf "$scratch/source.tar.gz" -C "$scratch" "$tag"
mv -- "$scratch/source.tar.gz" "$output"
