#!/usr/bin/env python3
"""Exercise the shell verifier with fake SDK executables and synthetic XML, not an APK."""
import os
from pathlib import Path
import subprocess
import tempfile
import unittest
import xml.etree.ElementTree as ET

ROOT=Path(__file__).resolve().parents[1]
A='{http://schemas.android.com/apk/res/android}'
MANIFEST='''<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="org.still.companion" android:versionCode="261"><application android:allowBackup="false" android:fullBackupContent="false" android:dataExtractionRules="@xml/still_data_extraction"><activity android:name="org.still.companion.StillActivity" android:exported="true"><intent-filter><action android:name="android.intent.action.MAIN"/><category android:name="android.intent.category.LAUNCHER"/></intent-filter></activity></application></manifest>'''
DIGEST='a'*64

class ReleaseToolChecks(unittest.TestCase):
    def setUp(self):
        self.temp=tempfile.TemporaryDirectory(); self.addCleanup(self.temp.cleanup)
        self.path=Path(self.temp.name); sdk=self.path/'sdk'; self.report=self.path/'report'
        self.apk=self.path/'synthetic.apk'; self.apk.write_bytes(b'Not an APK; synthetic shell fixture only')
        self.manifest=self.path/'manifest.xml'; self.manifest.write_text(MANIFEST)
        self.extraction=self.path/'extraction.xml'; self.extraction.write_bytes((ROOT/'app/src/main/res/xml/still_data_extraction.xml').read_bytes())
        self.env=os.environ.copy(); self.env.update(ANDROID_HOME=str(sdk),STILL_SIGNER_SHA256=DIGEST,
            STILL_VERSION_CODE='261',FAKE_MANIFEST=str(self.manifest),FAKE_RULES=str(self.extraction),FAKE_DIGEST=DIGEST)
        self.env.pop('SDK_BUILD_TOOLS_VERSION',None)
        def tool(rel,body):
            p=sdk/rel; p.parent.mkdir(parents=True,exist_ok=True); p.write_text('#!/usr/bin/env bash\nset -eu\n'+body); p.chmod(0o755)
        tool('cmdline-tools/latest/bin/apkanalyzer', '''
if [[ "$1 $2" == "manifest print" ]]; then
    cat "$FAKE_MANIFEST"
elif [[ "$1 $2 $3 $4" == "resources xml --file /res/gD.xml" ]]; then
    cat "$FAKE_RULES"
elif [[ "$1 $2 $3 $4 $5 $6 $7 $8" == "resources value --config default --type xml --name still_data_extraction" ]]; then
    echo res/gD.xml
else
    exit 8
fi
''')
        tool('build-tools/37.0.0/aapt2','[[ "$1 $2 $3" == "dump resources --no-values" ]] || exit 11\necho "resource 0x7f1601c1 xml/still_data_extraction"\n')
        tool('build-tools/37.0.0/apksigner','[[ "$1 $2 $3" == "verify --verbose --print-certs" ]] || exit 9\n[[ "${FAKE_BAD_SIGNATURE:-0}" == 0 ]] || exit 1\nprintf "Number of signers: %s\\nV3.0 Signer: certificate SHA-256 digest: %s\\n" "${FAKE_SIGNER_COUNT:-1}" "$FAKE_DIGEST"\n')
        tool('build-tools/37.0.0/zipalign','[[ "$1 $2 $3 $4 $5" == "-c -P 16 -v 4" ]] || exit 10\n[[ "${FAKE_BAD_ALIGNMENT:-0}" == 0 ]] || exit 1\necho fixture\n')
    def run_verify(self,mode='release',success=True):
        p=subprocess.run(['bash',str(ROOT/'still-tests/verify-apk.sh'),mode,str(self.apk),str(self.report)],env=self.env,text=True,capture_output=True)
        self.assertEqual(p.returncode==0,success,p.stdout+p.stderr)
        self.assertEqual((self.report/'RESULT.txt').is_file(),success)
        return p
    def test_valid_release_fixture(self):
        self.run_verify(); self.assertTrue((self.report/'components.json').is_file()); self.assertTrue((self.report/'apk-sha256.txt').is_file())
        self.assertEqual((self.report/'signer-sha256.txt').read_text().strip(), DIGEST)
    def test_numeric_backup_reference(self):
        self.manifest.write_text(MANIFEST.replace('@xml/still_data_extraction', '@ref/0x7f1601c1')); self.run_verify()
    def test_incorrect_numeric_backup_reference(self):
        self.manifest.write_text(MANIFEST.replace('@xml/still_data_extraction', '@ref/0x7f1601c2')); self.run_verify(success=False)
    def test_wrong_signer(self):
        self.env['FAKE_DIGEST']='b'*64; self.run_verify(success=False)
    def test_multiple_signers(self):
        self.env['FAKE_SIGNER_COUNT']='2'; self.run_verify(success=False)
    def test_unsigned(self):
        self.env['FAKE_BAD_SIGNATURE']='1'; self.run_verify(success=False)
    def test_alignment_failure(self):
        self.env['FAKE_BAD_ALIGNMENT']='1'; self.run_verify(success=False)
    def test_no_pinned_signer(self):
        self.env.pop('STILL_SIGNER_SHA256'); self.run_verify(success=False)
    def test_debuggable_release(self):
        self.manifest.write_text(MANIFEST.replace('<application ','<application android:debuggable="true" ')); self.run_verify(success=False)
    def test_debug_fixture(self):
        self.manifest.write_text(MANIFEST.replace('<application ','<application android:debuggable="true" ')); self.run_verify(mode='debug')
    def test_network_permission(self):
        self.manifest.write_text(MANIFEST.replace('<application ','<uses-permission-sdk-23 android:name="android.permission.INTERNET"/><application ')); self.run_verify(success=False)
    def test_incomplete_backup_rules(self):
        self.extraction.write_text('<data-extraction-rules><cloud-backup/><device-transfer/></data-extraction-rules>'); self.run_verify(success=False)
    def test_no_overwrite(self):
        self.report.mkdir(); marker=self.report/'old.txt'; marker.write_text('old evidence'); self.run_verify(success=False); self.assertEqual(marker.read_text(),'old evidence')

if __name__=='__main__': unittest.main(verbosity=2)
