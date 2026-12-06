from pathlib import Path
import xml.etree.ElementTree as ET
import re
root=Path(__file__).resolve().parents[1]
main=root/'app/src/main'
companion=main/'java/org/still/companion'
android='{http://schemas.android.com/apk/res/android}'
watch_settings=(companion/'WatchSettings.kt').read_text()
activity=(companion/'StillActivity.kt').read_text()
manifest=ET.parse(main/'AndroidManifest.xml').getroot()
activities={a.get(android+'name') for a in manifest.findall('.//activity')}
shortcuts=re.findall(r'^    (\w+)\("[^"]+", DeviceSection\.\w+, "(pref_screen_\w+)"(?:, "(pref_screen_\w+)")?\)',watch_settings,re.M)
assert len(shortcuts)==5,shortcuts
coordinator_screens=(main/'java/nodomain/freeyourgadget/gadgetbridge/activities/devicesettings/DeviceSpecificSettingsScreen.java').read_text()
screens=dict(re.findall(r'"(pref_screen_\w+)", R\.xml\.(\w+)',coordinator_screens))
screens['pref_screen_heartrate_monitoring']='devicesettings_heartrate_sleep_alert_activity_stress_spo2'
for shortcut,primary,alternate in shortcuts:
    for key in filter(None,(primary,alternate)):
        xml=ET.parse(main/'res/xml'/f'{screens[key]}.xml').getroot()
        assert any(node.tag.endswith('PreferenceScreen') and node.get(android+'key')==key for node in xml.iter()),(shortcut,key)
for target in ['.activities.NotificationManagementActivity','.activities.SleepAsAndroidPreferencesActivity','.activities.preferences.HealthConnectPreferencesActivity','.activities.automations.AutomationsSettingsActivity','.activities.devicesettings.DeviceSettingsActivity']:
    assert target in activities,target
assert 'deviceShortcutScreens(device)[shortcut]' in activity
assert 'EXTRA_PREF_SCREEN, screen' in activity
assert 'filterIsInstance<XmlScreenSetting>()' in activity
print('PASS: primary and alternate device shortcuts resolve to existing screens; route recheck and legacy activities are present')
