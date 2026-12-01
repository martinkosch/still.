#!/usr/bin/env python3
"""Static source/RemoteViews checks and browser preview behavior, not native inflation."""
from pathlib import Path
import xml.etree.ElementTree as ET
import re
import os
root=Path(__file__).resolve().parents[1]
res=root/'app/src/main/res'
base=root/'app/src/main/java'
pkg=base/'org/still/companion'
android='{http://schemas.android.com/apk/res/android}'
xmls=[*res.glob('layout/still_notification*.xml'),*res.glob('drawable/still_notification*.xml'),res/'values/still_notification_strings.xml']
for p in xmls: ET.parse(p)
assert len(xmls)==11,len(xmls)
metric=ET.parse(res/'layout/still_notification_metric.xml').getroot()
byid={n.get(android+'id'):n for n in metric.iter()}
assert byid['@+id/still_notif_icon'].get(android+'layout_width')=='18dp'
assert byid['@+id/still_notif_icon'].get(android+'layout_height')=='18dp'
assert byid['@+id/still_notif_icon'].get(android+'layout_marginEnd')=='6dp'
assert byid['@+id/still_notif_value'].get(android+'textSize')=='20sp'
assert byid['@+id/still_notif_unit'].get(android+'textSize')=='11sp'
assert all(android+'background' not in n.attrib for p in res.glob('layout/still_notification*.xml') for n in ET.parse(p).getroot().iter())
assert ET.parse(res/'drawable/still_notification.xml').getroot()[0].get(android+'pathData')=='M2,12h4l3,-7 4,14 3,-7h6'
controller=(pkg/'StillActivityNotification.kt').read_text()
reader=(pkg/'ActivityNotificationReader.kt').read_text()
for kind,name in re.findall(r'R\.(layout|drawable|string|id)\.(still_[a-z_]+)',controller):
    if kind in ('layout','drawable'):
        assert (res/kind/(name+'.xml')).is_file(),name
    elif kind=='id':
        assert any('@+id/'+name in p.read_text() for p in res.glob('layout/still_notification*.xml')),name
    else:
        assert any('name="'+name+'"' in p.read_text() for p in res.glob('values/*.xml')),name
for part in ['setOngoing(true)','setSilent(true)','setOnlyAlertOnce(true)','setPublicVersion(public)','FLAG_IMMUTABLE','DecoratedCustomViewStyle','setCustomBigContentView','RelativeSizeSpan(11f / 20f)','manager.notify(GB.NOTIFICATION_ID','withContext(Dispatchers.IO)','generation == token','currentKey(selected()) == target','ACTION_TIMEZONE_CHANGED','ACTION_DATE_CHANGED','scope.cancel()']:
    assert part in controller,part
for forbidden in ['GBApplication.deviceService(', 'onFetchRecordedData(', 'startForeground(', 'startService(', 'AppWidgetProvider', 'WorkManager', 'AlarmManager']:
    assert forbidden not in controller+reader,forbidden
for part in ['acquireDbReadOnly','getHeartRateRestingSampleProvider','getPaiSampleProvider','paiToday','supportsRecordedActivities','supportsPaiTime','getAllActivitySamples','intensityMinutes']:
    assert part in reader,part
assert 'getSleepSessionProvider' not in reader and 'getActivityTrackProvider' not in reader
assert 'baseActivitySummaryDao' in reader and 'BaseActivitySummaryDao.Properties.DeviceId.eq(dbId)' in reader
assert 'supportsActiveCalories' not in reader and 'supportsActivityDistance' not in reader
service=(base/'nodomain/freeyourgadget/gadgetbridge/service/DeviceCommunicationService.java').read_text()
gb=(base/'nodomain/freeyourgadget/gadgetbridge/util/GB.java').read_text()
assert service.count('StillActivityNotification.start(this)')==1
assert service.count('StillActivityNotification.stop()')==1
assert 'StillActivityNotification.requestRefresh();\n            return;' in gb
assert 'StillActivityNotification.OPEN_TODAY' in (pkg/'StillActivity.kt').read_text()
print(f'PASS: {len(xmls)} XML resources, IDs, approved icon geometry and typography, adaptive layout, one service notification, sanitized public version, read-only day scope and lifecycle hooks (static only)')
from playwright.sync_api import sync_playwright
with sync_playwright() as pw:
    browser=pw.chromium.launch(executable_path=os.environ.get('CHROMIUM_PATH','/usr/bin/chromium'),headless=True,args=['--no-sandbox'])
    for width in (320,390,800):
        page=browser.new_page(viewport={'width':width,'height':650})
        page.set_content((root/'still-docs/notification-dev5.7.html').read_text())
        assert page.locator('.metric:visible').count()==6
        assert page.locator('[data-kind=battery] .value').text_content()=='82\u00a0%'
        page.locator('.arrow').click()
        assert page.locator('.metric:visible').count()==3
        assert page.locator('[data-kind=battery]').is_visible()
        page.locator('.arrow').click()
        assert page.locator('.metric:visible').count()==6
        page.locator('[data-mode=partial]').click()
        assert page.locator('.metric:visible').count()==3
        assert not page.locator('.arrow').is_visible()
        page.locator('[data-theme=light]').click()
        assert page.locator('.shade.light').count()==1
        assert page.evaluate('document.documentElement.scrollWidth <= innerWidth')
        page.locator('[data-mode=all]').click()
        assert page.locator('.metric:visible').count()==6
        page.close()
    browser.close()
print('PASS: browser preview at 320/390/800 px, compact/expanded, missing-field layout, light mode and percentage formatting')
