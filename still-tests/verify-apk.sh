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
mkdir -p "$report"
# Check the exact file; no output marked PASS until every command succeeds.
"$signer" verify --verbose --print-certs "$apk" > "$report/signature.txt"
"$aligner" -c -P 16 -v 4 "$apk" > "$report/alignment.txt"
"$analyzer" manifest print "$apk" > "$report/manifest.xml"
"$analyzer" resources xml --file /res/xml/still_data_extraction.xml "$apk" > "$report/data-extraction.xml"
python3 "$script_dir/check-apk-manifest.py" "$report/manifest.xml" --mode "$mode" \
    --version-code "${STILL_VERSION_CODE:-264}" --extraction-rules "$report/data-extraction.xml" \
    --inventory "$report/components.json" | tee "$report/manifest-check.txt"
# For a release, pin the signer digest independently (not the digest copied from this candidate).
if [[ "$mode" == release ]]; then
    [[ -n "${STILL_SIGNER_SHA256:-}" ]] || { echo 'Set STILL_SIGNER_SHA256 to the independently trusted release certificate SHA-256.' >&2; exit 1; }
    python3 - "$report/signature.txt" "$STILL_SIGNER_SHA256" <<'PY'
import re,sys
from pathlib import Path
expected=sys.argv[2].replace(':','').lower()
actual=re.findall(r'^Signer #\d+ certificate SHA-256 digest:\s*([0-9a-fA-F:]+)\s*$',Path(sys.argv[1]).read_text(),re.M)
actual=[x.replace(':','').lower() for x in actual]
if not re.fullmatch(r'[0-9a-f]{64}',expected) or actual != [expected]:
    raise SystemExit('FAIL: release certificate digest mismatch or unexpected signer count')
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
