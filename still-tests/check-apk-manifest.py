#!/usr/bin/env python3
"""Check decoded APK XML; inventory exports. Static gate, not a full security audit."""
import argparse
import copy
import json
from pathlib import Path
import xml.etree.ElementTree as ET

ANDROID = '{http://schemas.android.com/apk/res/android}'
APP_ID = 'org.still.companion'
LAUNCHER = APP_ID + '.StillActivity'
UPSTREAM = 'nodomain.freeyourgadget.gadgetbridge'
FORBIDDEN = {'android.permission.INTERNET', 'nodomain.freeyourgadget.internethelper.INTERNET'}
DOMAINS = {'root', 'file', 'database', 'sharedpref', 'external', 'device_root',
           'device_file', 'device_database', 'device_sharedpref'}
PRIVATE_ACTIVITIES = {UPSTREAM + '.activities.' + x for x in (
    'AuthKeyActivity', 'DeviceDeleteActivity', 'BackupRestoreProgressActivity',
    'DataManagementActivity', 'debug.preferences.PreferenceManagerActivity')}
COMPONENTS = {'activity', 'activity-alias', 'service', 'receiver', 'provider'}


def name_of(node, package):
    name = node.get(ANDROID+'name', '')
    if name.startswith('.'):
        return package+name
    if '.' not in name and name:
        return package+'.'+name
    return name


def issues(root, mode=None, version_code=None, extraction_id=None):
    errors = []
    if root.tag != 'manifest' or root.get('package') != APP_ID:
        errors.append('Unexpected application ID')
    if root.get(ANDROID+'sharedUserId'):
        errors.append('Shared Android UID is not allowed')
    if version_code is not None and root.get(ANDROID+'versionCode') != str(version_code):
        errors.append('Unexpected versionCode; expected '+str(version_code))
    permissions = {node.get(ANDROID+'name') for node in root if node.tag.startswith('uses-permission')}
    for permission in sorted(FORBIDDEN & permissions):
        errors.append('Forbidden permission: '+permission)
    app = root.find('application')
    if app is None:
        return errors+['Missing application element']
    if app.get(ANDROID+'allowBackup') != 'false':
        errors.append('Automatic backup not explicitly disabled')
    if app.get(ANDROID+'fullBackupContent') != 'false':
        errors.append('Legacy full backup not explicitly disabled')
    ref = app.get(ANDROID+'dataExtractionRules', '')
    if extraction_id is None:
        numeric_ref = ref.startswith(('@0x', '@ref/0x'))
    else:
        numeric_ref = ref.lower() in ('@'+extraction_id.lower(), '@ref/'+extraction_id.lower())
    if ref != '@xml/still_data_extraction' and not numeric_ref:
        errors.append('Missing or unexpected data extraction rules reference')
    if mode == 'release':
        if app.get(ANDROID+'debuggable', 'false') != 'false':
            errors.append('Release is debuggable')
        if app.get(ANDROID+'testOnly', 'false') != 'false':
            errors.append('Release marked testOnly')
    elif mode == 'debug' and app.get(ANDROID+'debuggable') != 'true':
        errors.append('Expected a debuggable development APK')
    launchers = []
    for activity in list(app.findall('activity'))+list(app.findall('activity-alias')):
        name = name_of(activity, root.get('package', ''))
        filters = activity.findall('intent-filter')
        if name in PRIVATE_ACTIVITIES and (activity.get(ANDROID+'exported') == 'true' or
                (activity.get(ANDROID+'exported') is None and filters)):
            errors.append('Sensitive activity is exported: '+name)
        for intent in filters:
            actions = {n.get(ANDROID+'name') for n in intent.findall('action')}
            categories = {n.get(ANDROID+'name') for n in intent.findall('category')}
            if 'android.intent.action.MAIN' in actions and 'android.intent.category.LAUNCHER' in categories:
                launchers.append(name)
                if activity.get(ANDROID+'exported') != 'true' or activity.get(ANDROID+'enabled') == 'false':
                    errors.append('Launcher must be enabled and exported')
    if launchers != [LAUNCHER]:
        errors.append('Unexpected launcher list: '+repr(launchers))
    return errors


def extraction_issues(root):
    if root.tag != 'data-extraction-rules':
        return ['Unexpected data-extraction-rules root']
    errors = []
    for section in ('cloud-backup', 'device-transfer'):
        nodes = root.findall(section)
        if len(nodes) != 1:
            errors.append('Expected exactly one '+section)
            continue
        node = nodes[0]
        if node.findall('include'):
            errors.append('Unexpected include rules in '+section)
        covered = {x.get('domain') for x in node.findall('exclude') if x.get('path') == '.'}
        missing = DOMAINS - covered
        if missing:
            errors.append(section+' missing full-domain exclusions: '+', '.join(sorted(missing)))
    return errors


def inventory(root):
    package = root.get('package', '')
    app = root.find('application')
    records = []
    if app is not None:
        for node in app:
            if node.tag not in COMPONENTS:
                continue
            record = {'type': node.tag, 'name': name_of(node, package),
                      'exported': node.get(ANDROID+'exported', 'unspecified'),
                      'enabled': node.get(ANDROID+'enabled', 'unspecified'),
                      'permission': node.get(ANDROID+'permission', app.get(ANDROID+'permission')),
                      'readPermission': node.get(ANDROID+'readPermission'),
                      'writePermission': node.get(ANDROID+'writePermission'),
                      'authorities': node.get(ANDROID+'authorities'),
                      'targetActivity': node.get(ANDROID+'targetActivity'),
                      'actions': sorted({x.get(ANDROID+'name', '') for x in node.findall('intent-filter/action')})}
            records.append(record)
    return {'applicationId': package, 'versionCode': root.get(ANDROID+'versionCode'),
            'versionName': root.get(ANDROID+'versionName'),
            'extractionRulesReference': app.get(ANDROID+'dataExtractionRules') if app is not None else None,
            'permissions': sorted({x.get(ANDROID+'name', '') for x in root if x.tag.startswith('uses-permission')}),
            'components': sorted(records, key=lambda x:(x['type'],x['name']))}


def self_test():
    xml = '''<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="org.still.companion" android:versionCode="261"><application android:allowBackup="false" android:fullBackupContent="false" android:dataExtractionRules="@xml/still_data_extraction"><activity android:name="org.still.companion.StillActivity" android:exported="true"><intent-filter><action android:name="android.intent.action.MAIN"/><category android:name="android.intent.category.LAUNCHER"/></intent-filter></activity></application></manifest>'''
    root = ET.fromstring(xml)
    assert not issues(root, 'release', 261)
    assert issues(root, 'release', 260)
    for permission in FORBIDDEN:
        for tag in ('uses-permission', 'uses-permission-sdk-23'):
            r=copy.deepcopy(root); ET.SubElement(r, tag, {ANDROID+'name':permission})
            assert any(permission in err for err in issues(r))
    for attr, value in [('allowBackup','true'), ('fullBackupContent','true'),
                        ('dataExtractionRules','@xml/other'), ('debuggable','true'), ('testOnly','true')]:
        r=copy.deepcopy(root); r.find('application').set(ANDROID+attr,value)
        assert issues(r,'release'), attr
    r=copy.deepcopy(root); r.set(ANDROID+'sharedUserId','x'); assert issues(r)
    r=copy.deepcopy(root); r.set('package','wrong.package'); assert issues(r)
    r=copy.deepcopy(root); r.find('application/activity').set(ANDROID+'name','org.example.Wrong'); assert issues(r)
    r=copy.deepcopy(root); r.find('application/activity').set(ANDROID+'exported','false'); assert issues(r)
    r=copy.deepcopy(root); ET.SubElement(r.find('application'),'activity',{ANDROID+'name':next(iter(PRIVATE_ACTIVITIES)),ANDROID+'exported':'true'}); assert issues(r)
    r=copy.deepcopy(root); r.find('application').append(copy.deepcopy(r.find('application/activity'))); assert issues(r)
    r=copy.deepcopy(root); r.find('application').set(ANDROID+'debuggable','true'); assert not issues(r,'debug')
    e=ET.Element('data-extraction-rules')
    for section in ('cloud-backup','device-transfer'):
        n=ET.SubElement(e,section)
        for domain in sorted(DOMAINS): ET.SubElement(n,'exclude',{'domain':domain,'path':'.'})
    assert not extraction_issues(e)
    r=copy.deepcopy(e); r.find('cloud-backup').remove(r.find('cloud-backup/exclude')); assert extraction_issues(r)
    r=copy.deepcopy(e); ET.SubElement(r.find('device-transfer'),'include',{'domain':'file','path':'.'}); assert extraction_issues(r)
    assert inventory(root)['components'][0]['name']==LAUNCHER
    print('PASS: decoded-manifest and extraction-rules checker tests (synthetic XML, not an actual APK)')


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('manifest', nargs='?')
    parser.add_argument('--self-test', action='store_true')
    parser.add_argument('--mode', choices=['debug','release'])
    parser.add_argument('--version-code', type=int)
    parser.add_argument('--extraction-rules', type=Path)
    parser.add_argument('--extraction-id')
    parser.add_argument('--inventory', type=Path)
    args = parser.parse_args()
    if args.self_test:
        self_test()
    elif args.manifest:
        root = ET.parse(args.manifest).getroot()
        errors = issues(root, args.mode, args.version_code, args.extraction_id)
        if args.extraction_rules:
            errors.extend(extraction_issues(ET.parse(args.extraction_rules).getroot()))
        if args.inventory:
            args.inventory.write_text(json.dumps(inventory(root), indent=2)+'\n')
        if errors:
            raise SystemExit('\n'.join('FAIL: '+error for error in errors))
        print('PASS: decoded APK manifest checks'+(' and extraction-rules content' if args.extraction_rules else ' (rules reference only)'))
    else:
        parser.error('provide decoded manifest XML or --self-test')
