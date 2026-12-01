#!/usr/bin/env python3
"""Inventory the two checked-in manifest layers. Not AGP's merged manifest."""
import argparse
import importlib.util
import json
from pathlib import Path
import xml.etree.ElementTree as ET

ROOT=Path(__file__).resolve().parents[1]
MOD=importlib.util.spec_from_file_location('manifest_checks',ROOT/'still-tests/check-apk-manifest.py')
checks=importlib.util.module_from_spec(MOD); MOD.loader.exec_module(checks)
A=checks.ANDROID
T='{http://schemas.android.com/tools}'

def inspect():
    main=ET.parse(ROOT/'app/src/main/AndroidManifest.xml').getroot()
    private=ET.parse(ROOT/'app/src/mainline/AndroidManifest.xml').getroot()
    errors=[]
    main_app=main.find('application'); private_app=private.find('application')
    assert main_app is not None and private_app is not None
    if main_app.get(A+'allowBackup')!='false' or main_app.get(A+'fullBackupContent')!='false':
        errors.append('Backup flags not disabled in base manifest')
    if private_app.get(A+'dataExtractionRules')!='@xml/still_data_extraction':
        errors.append('Unexpected mainline extraction rules')
    errors+=checks.extraction_issues(ET.parse(ROOT/'app/src/main/res/xml/still_data_extraction.xml').getroot())
    removed={(n.tag,n.get(A+'name')) for root in (main,private) for n in root if n.get(T+'node')=='remove'}
    for tag in ('uses-permission','uses-permission-sdk-23'):
        for p in checks.FORBIDDEN:
            if (tag,p) not in removed: errors.append(f'Missing source removal: {tag} {p}')
    for n in private_app.findall('activity'):
        name=checks.name_of(n,checks.UPSTREAM)
        if name in checks.PRIVATE_ACTIVITIES and n.get(A+'exported')!='false':
            errors.append('Sensitive activity not explicitly private: '+name)
    declared_private={checks.name_of(n,checks.UPSTREAM) for n in private_app.findall('activity') if n.get(A+'exported')=='false'}
    if checks.PRIVATE_ACTIVITIES-declared_private: errors.append('Missing explicit private activity overrides')
    # Source inventory only: keep separate layers, do not pretend to merge library manifests.
    layers=[]
    for label,root in [('base',main),('mainline-overlay',private)]:
        root.set('package',checks.UPSTREAM)
        data=checks.inventory(root)
        layers.append({'layer':label,'explicitlyExported':[x for x in data['components'] if x['exported']=='true'],
                       'componentsWithUnspecifiedExport':[x for x in data['components'] if x['exported']=='unspecified'],
                       'allComponents':data['components'],
                       'permissionDeclarations':[{'type':n.tag,'name':n.get(A+'name'),'operation':n.get(T+'node','declare'),'maxSdkVersion':n.get(A+'maxSdkVersion')} for n in root if n.tag.startswith('uses-permission')]})
    base=ROOT/'app/src/main/java/nodomain/freeyourgadget/gadgetbridge'
    for rel in ('service/devices/huami/zeppos/services/ZeppOsAuthenticationService.java','service/devices/huami/operations/init/InitOperation2021.java'):
        if 'GB.hexdump(finalSharedSessionAES)' in (base/rel).read_text(): errors.append('Session key hexdump present: '+rel)
    auth=ET.parse(ROOT/'app/src/main/res/layout/activity_auth_key.xml').getroot()
    edits=[n for n in auth.iter() if n.tag.endswith('TextInputEditText')]
    if len(edits)!=2 or any('textPassword' not in n.get(A+'inputType','') or n.get(A+'saveEnabled')!='false' or n.get(A+'importantForAutofill')!='no' for n in edits):
        errors.append('Credential field privacy attributes changed')
    for rel in ('activities/AuthKeyActivity.kt','activities/debug/preferences/PreferenceManagerActivity.java'):
        if 'FLAG_SECURE' not in (base/rel).read_text(): errors.append('Secure window flag missing: '+rel)
    for rel in ('util/InternetHelperSingleton.kt','util/internethelper/InternetHelperBinding.kt','GBApplication.kt'):
        if 'BuildConfig.PRIVATE_STILL' not in (base/rel).read_text(): errors.append('Private flavor network guard missing: '+rel)
    return {'scope':'source manifest layers only; dependencies, merger, compiled resources and runtime not inspected',
            'layers':layers,'removalDirectives':sorted([list(x) for x in removed]),'errors':errors}

if __name__=='__main__':
    p=argparse.ArgumentParser(description=__doc__); p.add_argument('--output',type=Path); args=p.parse_args()
    report=inspect()
    if args.output: args.output.write_text(json.dumps(report,indent=2)+'\n')
    for layer in report['layers']:
        print(f"{layer['layer']}: {len(layer['explicitlyExported'])} explicitly exported declarations; {len(layer['componentsWithUnspecifiedExport'])} unspecified")
    if report['errors']: raise SystemExit('\n'.join('FAIL: '+x for x in report['errors']))
    print('PASS: selected source privacy invariants (not merged APK or runtime checks)')
