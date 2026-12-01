from pathlib import Path
from playwright.sync_api import sync_playwright
import os
root=Path(__file__).resolve().parents[1]
p=root/'still-docs'/'mockup-dev5.2.7.html'
with sync_playwright() as pw:
    browser=pw.chromium.launch(executable_path=os.environ.get('CHROMIUM_PATH','/usr/bin/chromium'),headless=True,args=['--no-sandbox'])
    page=browser.new_page(viewport={'width':1050,'height':930})
    errors=[];page.on('pageerror',lambda e: errors.append(str(e)))
    page.set_content(p.read_text());page.wait_for_selector('h2')
    screen=page.locator('#screen'); dialog=page.locator('#dialog')
    def enter(name):
        screen.get_by_role('button',name=name,exact=True).click()
        assert screen.locator('h2').inner_text()==name
    def back():
        screen.get_by_role('button',name='Back to Device').click()
        assert screen.locator('h2').inner_text()=='Your watch.'
    def close(): page.evaluate('closeDialog()')
    def state_value(page,i): return page.evaluate(f"state.values[{i}]")
    page.evaluate("go('Device')")
    assert screen.locator('.panel').count()==2
    assert screen.locator('.settingrow').count()==8
    assert screen.get_by_role('button',name='Sync now',exact=True).count()==1
    assert screen.get_by_role('button',name='Reconnect',exact=True).count()==0
    assert 'Last successful sync' not in screen.inner_text() and 'No forecast' not in screen.inner_text()
    assert 'Quick settings' not in screen.inner_text() and 'Forget watch' not in screen.inner_text()
    enter('Watch');assert 'Always-on display' in screen.inner_text() and 'Heart rate interval' not in screen.inner_text()
    assert screen.get_by_role('button',name='All watch settings',exact=True).count()==1
    screen.get_by_role('button',name='Display and watchface settings').click();assert 'Existing Gadgetbridge screen' in dialog.inner_text();close();back()
    enter('Health monitoring');assert 'Always-on display' not in screen.inner_text() and screen.locator('.settingrow').count()==6
    screen.get_by_role('button',name='Heart rate interval 1 minute').click();assert 'Last reported: 1 minute' in dialog.inner_text()
    dialog.get_by_role('button',name='5 minutes',exact=True).click();assert 'Requested 5 minutes' in screen.inner_text()
    page.wait_for_function('state.configPending===null');assert state_value(page,0)=='5 minutes'
    assert 'Watch reported 5 minutes' in screen.inner_text()
    # Escape closes a modal without leaving the category; next Escape backs out.
    screen.get_by_role('button',name='More health settings').click();page.keyboard.press('Escape');assert screen.locator('h2').inner_text()=='Health monitoring';page.keyboard.press('Escape');assert screen.locator('h2').inner_text()=='Your watch.'
    enter('Everyday features');assert 'Alarms' in screen.inner_text() and 'Reminders' in screen.inner_text();back()
    enter('Notifications');assert screen.get_by_role('button',name='Notification forwarding').count()==1
    screen.get_by_role('button',name='Notification access').click();assert 'Android system screen' in dialog.inner_text();close();back()
    enter('Integrations');assert 'No forecast received yet' in screen.inner_text()
    screen.get_by_role('switch',name='Receive local weather').click();page.evaluate('deliverMockWeather(true)');assert '8 °C' in screen.inner_text()
    screen.get_by_role('button',name='°F',exact=True).click();assert '46 °F' in screen.inner_text()
    screen.get_by_role('button',name='Set up Breezy Weather').click();assert 'not authenticated' in dialog.inner_text();close()
    for name in ['Health Connect','Sleep as Android','Automation']: assert screen.get_by_role('button',name=name,exact=True).count()==1
    back();enter('Data management');screen.get_by_role('button',name='Export health data').click();assert 'Export daily summaries' in dialog.inner_text();close()
    screen.get_by_role('button',name='Backup & restore').click();assert 'authentication keys' in dialog.inner_text();close();back()
    enter('App settings');screen.get_by_role('button',name='Customize dashboard').click();assert 'Your dashboard.' in dialog.inner_text();close();back()
    enter('Advanced');screen.get_by_role('button',name='Forget watch and delete local data').click();assert dialog.get_by_role('button',name='Forget and delete').is_disabled();close()
    screen.get_by_role('button',name='Disconnect',exact=True).click();close();back()
    assert screen.get_by_role('button',name='Reconnect',exact=True).count()==1 and screen.get_by_role('button',name='Sync now',exact=True).count()==0
    enter('Health monitoring');assert screen.get_by_role('button',name='Heart rate interval',exact=False).is_disabled();back()
    screen.get_by_role('button',name='Reconnect',exact=True).click();close();assert screen.get_by_role('button',name='Sync now',exact=True).count()==1
    page.evaluate("setMode('empty')");assert screen.get_by_role('button',name='Pair a watch',exact=True).count()==1
    assert '82%' not in screen.inner_text();enter('Health monitoring');assert 'Select a watch' in screen.inner_text();assert screen.locator('.settingrow').count()==0;back()
    enter('Data management');assert screen.get_by_role('button',name='Export health data').is_disabled();assert screen.get_by_role('button',name='Backup & restore').is_enabled();back()
    enter('Advanced');assert screen.get_by_role('button',name='Forget watch and delete local data').count()==0;back()
    page.evaluate("setMode('sample'); go('Device')");page.locator('.phone').screenshot(path='/tmp/still-dev5.2.5-device-preview.png')
    enter('Health monitoring');page.locator('.phone').screenshot(path='/tmp/still-dev5.2.5-health-preview.png')
    page.evaluate("go('History')");assert screen.locator('h2').inner_text()=='Your trends.';page.evaluate("go('Device')");assert screen.locator('h2').inner_text()=='Your watch.'
    assert not errors,errors
    mobile=browser.new_page(viewport={'width':390,'height':844},has_touch=True,is_mobile=True,device_scale_factor=1)
    mobile.on('pageerror',lambda e:errors.append(str(e)));mobile.set_content(p.read_text());mobile.wait_for_selector('h2');mobile.evaluate("go('Device')")
    mobile.locator('#screen').get_by_role('button',name='Health monitoring',exact=True).tap();assert mobile.locator('#screen h2').inner_text()=='Health monitoring'
    mobile.locator('#screen').get_by_role('button',name='Back to Device').tap();assert mobile.locator('#screen h2').inner_text()=='Your watch.'
    assert not errors,errors
    browser.close()
print('PASS: all eight Device categories, settings, handoffs, confirmations, weather, connected/disconnected/empty, desktop keyboard and mobile touch')
