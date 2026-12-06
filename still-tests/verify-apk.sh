#!/usr/bin/env bash
# Verify an actual signed APK, and write inspectable evidence. Fails closed.
set -euo pipefail
if (( $# != 3 )); then echo 'Usage: verify-apk.sh debug|release APK NEW_REPORT_DIRECTORY' >&2; exit 2; fi
mode="$1"; apk="$2"; report="$3"
[[ "$mode" == debug || "$mode" == release ]] || { echo 'Invalid mode' >&2; exit 2; }
[[ -f "$apk" ]] || { echo 'APK not found' >&2; exit 1; }
[[ ! -e "$report" ]] || { echo 'Choose a new report directory; refusing to overwrite evidence.' >&2; exit 1; }
script_dir=$(cd "$(dirname "$0")" && pwd)
source "$script_dir/sdk-tools.sh"
sdk=$(find_sdk)
analyzer=$(find_sdk_tool "$sdk" apkanalyzer)
signer=$(find_sdk_tool "$sdk" apksigner)
aligner=$(find_sdk_tool "$sdk" zipalign)
resources=$(find_sdk_tool "$sdk" aapt2)
mkdir -p "$report"
# Check the exact file; no output marked PASS until every command succeeds.
"$signer" verify --verbose --print-certs "$apk" > "$report/signature.txt"
"$aligner" -c -P 16 -v 4 "$apk" > "$report/alignment.txt"
"$analyzer" manifest print "$apk" > "$report/manifest.xml"
rules_path=$("$analyzer" resources value --config default --type xml --name still_data_extraction "$apk")
rules_id=$("$resources" dump resources --no-values "$apk" | awk '$1 == "resource" && $3 == "xml/still_data_extraction" {print $2}')
[[ "$rules_path" =~ ^res/[a-zA-Z0-9_/-]+\.xml$ && "$rules_id" =~ ^0x[[:xdigit:]]{8}$ ]] || {
    echo 'Could not resolve the compiled data extraction rules.' >&2; exit 1;
}
"$analyzer" resources xml --file "/$rules_path" "$apk" > "$report/data-extraction.xml"
python3 "$script_dir/check-apk-manifest.py" "$report/manifest.xml" --mode "$mode" \
    --version-code "${STILL_VERSION_CODE:-276}" --extraction-id "$rules_id" --extraction-rules "$report/data-extraction.xml" \
    --inventory "$report/components.json" | tee "$report/manifest-check.txt"
# For a release, pin the signer digest independently (not the digest copied from this candidate).
if [[ "$mode" == release ]]; then
    [[ -n "${STILL_SIGNER_SHA256:-}" ]] || { echo 'Set STILL_SIGNER_SHA256 to the independently trusted release certificate SHA-256.' >&2; exit 1; }
    python3 - "$report/signature.txt" "$STILL_SIGNER_SHA256" "$report/signer-sha256.txt" <<'PY'
import re,sys
from pathlib import Path
expected=sys.argv[2].replace(':','').lower()
report=Path(sys.argv[1]).read_text()
digests=re.findall(r'^(?:Signer #\d+|V\d+(?:\.\d+)? Signer(?: #\d+)?:) certificate SHA-256 digest:[ \t]*([0-9a-fA-F:]+)[ \t]*$',report,re.M)
actual={digest.replace(':','').lower() for digest in digests}
counts=re.findall(r'^Number of signers: (\d+)$',report,re.M)
if not re.fullmatch(r'[0-9a-f]{64}',expected) or actual != {expected} or counts != ['1']:
    raise SystemExit('FAIL: release certificate digest mismatch or unexpected signer count')
Path(sys.argv[3]).write_text(expected+'\n')
print('PASS: independently pinned release certificate digest')
PY
fi
python3 - "$apk" "$report/apk-sha256.txt" <<'PY'
import hashlib,sys
from pathlib import Path
p=Path(sys.argv[1])
with p.open('rb') as f: digest=hashlib.file_digest(f,'sha256').hexdigest() if hasattr(hashlib,'file_digest') else hashlib.sha256(f.read()).hexdigest()
Path(sys.argv[2]).write_text(f'{digest}  {p.name}\n')
PY
printf 'PASS: %s signed APK static checks. Hardware validation and release review are separate.\n' "$mode" | tee "$report/RESULT.txt"
