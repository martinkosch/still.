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
shortcuts=re.findall(r'^    (\w+)\("[^"]+", DeviceSection\.\w+, "(pref_screen_\w+)"\)',watch_settings,re.M)
assert len(shortcuts)==5,shortcuts
for shortcut,key in shortcuts:
    found=re.search(r'DeviceShortcut\.'+shortcut+r' -> R\.xml\.(\w+) in roots',activity)
    assert found,shortcut
    xml=ET.parse(main/'res/xml'/f'{found[1]}.xml').getroot()
    assert any(node.tag.endswith('PreferenceScreen') and node.get(android+'key')==key for node in xml.iter()),(shortcut,key)
for target in ['.activities.NotificationManagementActivity','.activities.SleepAsAndroidPreferencesActivity','.activities.preferences.HealthConnectPreferencesActivity','.activities.automations.AutomationsSettingsActivity','.activities.devicesettings.DeviceSettingsActivity']:
    assert target in activities,target
assert 'shortcut in supportedDeviceShortcuts(device)' in activity
assert 'spec.findScreen(shortcut.screenKey) != null' in activity
print('PASS: five shortcut keys resolve to existing preference screens; all five targeted legacy activities are declared; route recheck present (static only)')
