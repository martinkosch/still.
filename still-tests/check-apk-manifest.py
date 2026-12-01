#!/usr/bin/env python3
"""Check decoded APK manifest (apkanalyzer manifest print). Not a full security audit."""
import argparse
import xml.etree.ElementTree as ET

ANDROID = '{http://schemas.android.com/apk/res/android}'
FORBIDDEN = {'android.permission.INTERNET', 'nodomain.freeyourgadget.internethelper.INTERNET'}


def issues(root):
    errors = []
    if root.get('package') != 'org.still.companion':
        errors.append('Unexpected application ID')
    permissions = {node.get(ANDROID+'name') for node in root if node.tag.startswith('uses-permission')}
    for permission in sorted(FORBIDDEN & permissions):
        errors.append('Forbidden permission: '+permission)
    app = root.find('application')
    if app is None:
        return errors+['Missing application element']
    if app.get(ANDROID+'allowBackup') != 'false':
        errors.append('Automatic backup not explicitly disabled')
    if not app.get(ANDROID+'dataExtractionRules'):
        errors.append('Missing data extraction rules reference')
    launchers = []
    for activity in list(app.findall('activity'))+list(app.findall('activity-alias')):
        for intent in activity.findall('intent-filter'):
            actions = {n.get(ANDROID+'name') for n in intent.findall('action')}
            categories = {n.get(ANDROID+'name') for n in intent.findall('category')}
            if 'android.intent.action.MAIN' in actions and 'android.intent.category.LAUNCHER' in categories:
                name = activity.get(ANDROID+'name', '')
                if name.startswith('.'):
                    name = root.get('package','')+name
                launchers.append(name)
    if launchers != ['org.still.companion.StillActivity']:
        errors.append('Unexpected launcher list: '+repr(launchers))
    return errors


def self_test():
    root = ET.fromstring('''<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="org.still.companion"><application android:allowBackup="false" android:dataExtractionRules="@xml/still_data_extraction"><activity android:name="org.still.companion.StillActivity"><intent-filter><action android:name="android.intent.action.MAIN"/><category android:name="android.intent.category.LAUNCHER"/></intent-filter></activity></application></manifest>''')
    assert not issues(root)
    for permission in FORBIDDEN:
        node = ET.SubElement(root, 'uses-permission-sdk-23', {ANDROID+'name':permission})
        assert any(permission in err for err in issues(root))
        root.remove(node)
    app = root.find('application')
    app.set(ANDROID+'allowBackup','true')
    assert any('backup' in err for err in issues(root))
    app.set(ANDROID+'allowBackup','false')
    root.set('package','wrong.package')
    assert any('application ID' in err for err in issues(root))
    root.set('package','org.still.companion')
    app.find('activity').set(ANDROID+'name','org.example.Wrong')
    assert any('launcher' in err for err in issues(root))
    print('PASS: decoded-manifest checker self-tests (synthetic XML, not an actual APK)')


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('manifest', nargs='?')
    parser.add_argument('--self-test', action='store_true')
    args = parser.parse_args()
    if args.self_test:
        self_test()
    elif args.manifest:
        errors = issues(ET.parse(args.manifest).getroot())
        if errors:
            raise SystemExit('\n'.join('FAIL: '+error for error in errors))
        print('PASS: APK manifest identity, launcher, backup flag, extraction-rules reference and prohibited network permissions')
    else:
        parser.error('provide decoded manifest XML or --self-test')
