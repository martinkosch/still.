#!/usr/bin/env bash
# Prompt locally or read CI passwords from the environment.
set -euo pipefail
mode="${1:-}"
if [[ "$mode" == --ci ]]; then shift; fi
if (( $# != 5 )); then echo 'Usage: sign-candidate.sh [--ci] UNSIGNED_APK KEYSTORE KEY_ALIAS OUTPUT_APK NEW_REPORT_DIR' >&2; exit 2; fi
password_args=()
if [[ "$mode" == --ci ]]; then
    : "${STILL_SIGN_STORE_PASS:?Missing keystore password}"
    : "${STILL_SIGN_KEY_PASS:?Missing signing key password}"
    password_args=(--ks-pass env:STILL_SIGN_STORE_PASS --key-pass env:STILL_SIGN_KEY_PASS)
else
    [[ -t 0 ]] || { echo 'Use an interactive terminal for password prompts.' >&2; exit 1; }
fi
unsigned="$1"; keystore="$2"; alias="$3"; output="$4"; report="$5"
[[ -f "$unsigned" && -f "$keystore" ]] || { echo 'Missing input APK or existing keystore.' >&2; exit 1; }
[[ ! -e "$output" && ! -e "$report" ]] || { echo 'Output/report already exists.' >&2; exit 1; }
[[ -n "${STILL_SIGNER_SHA256:-}" ]] || { echo 'Set STILL_SIGNER_SHA256 from the trusted keystore certificate first.' >&2; exit 1; }
script_dir=$(cd "$(dirname "$0")" && pwd)
source "$script_dir/sdk-tools.sh"
sdk=$(find_sdk)
signer=$(find_sdk_tool "$sdk" apksigner)
aligner=$(find_sdk_tool "$sdk" zipalign)
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
# Align before signing.
"$aligner" -P 16 -f 4 "$unsigned" "$tmp/aligned.apk"
"$signer" sign --ks "$keystore" --ks-key-alias "$alias" "${password_args[@]}" --out "$tmp/signed.apk" "$tmp/aligned.apk"
bash "$script_dir/verify-apk.sh" release "$tmp/signed.apk" "$report"
# Publish the output only after verification, and preserve the signed bytes.
mkdir -p "$(dirname "$output")"
cp -n "$tmp/signed.apk" "$output"
python3 - "$output" "$report/apk-sha256.txt" <<'PY'
import hashlib,sys
from pathlib import Path
p=Path(sys.argv[1]); digest=hashlib.sha256(p.read_bytes()).hexdigest()
expected=Path(sys.argv[2]).read_text().split()[0]
if digest != expected: raise SystemExit('FAIL: copied APK digest mismatch')
Path(sys.argv[2]).write_text(f'{digest}  {p.name}\n')
PY
printf 'Signed and statically verified: %s\n' "$output"
