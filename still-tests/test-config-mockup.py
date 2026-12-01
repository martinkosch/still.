from pathlib import Path
from playwright.sync_api import sync_playwright
import os
root=Path(__file__).resolve().parents[1]
with sync_playwright() as pw:
    browser=pw.chromium.launch(executable_path=os.environ.get('CHROMIUM_PATH','/usr/bin/chromium'),headless=True,args=['--no-sandbox'])
    page=browser.new_page(viewport={'width':1050,'height':930})
    errors=[];page.on('pageerror',lambda e: errors.append(str(e)))
    page.set_content((root/'still-docs/mockup-dev5.2.5.html').read_text());page.wait_for_selector('h2')
    screen=page.locator('#screen');dlg=page.locator('#dialog')
    page.evaluate("go('Device');openSection('Health monitoring')")
    def choose(value):
        screen.get_by_role('button',name='Heart rate interval',exact=False).click()
        dlg.get_by_role('button',name=value,exact=True).click()
    page.locator('#configOutcome').select_option('match');choose('5 minutes')
    assert page.evaluate('state.values[0]')=='1 minute'
    assert 'Requested 5 minutes · awaiting report' in screen.inner_text()
    assert screen.get_by_role('button',name='Heart rate interval',exact=False).is_disabled()
    assert screen.get_by_role('button',name='Stress monitoring',exact=False).is_disabled()
    page.locator('.phone').screenshot(path='/mnt/data/still-dev5.2.5-pending-preview.png')
    page.wait_for_function('state.configPending===null')
    assert page.evaluate('state.values[0]')=='5 minutes'
    assert 'Watch reported 5 minutes' in screen.inner_text()
    page.locator('.phone').screenshot(path='/mnt/data/still-dev5.2.5-reported-preview.png')
    page.locator('#configOutcome').select_option('different');choose('10 minutes')
    page.wait_for_function('state.configPending===null')
    assert page.evaluate('state.values[0]')=='5 minutes' and 'Watch reported a different value' in screen.inner_text()
    page.locator('#configOutcome').select_option('timeout');choose('15 minutes')
    page.wait_for_function('state.configPending===null')
    assert page.evaluate('state.values[0]')=='5 minutes' and 'No report received' in screen.inner_text()
    page.locator('#configOutcome').select_option('match');choose('20 minutes');page.evaluate("setMode('multi');selectMock('other')")
    page.wait_for_timeout(1600);assert page.evaluate('state.values[0]')=='1 minute'
    page.evaluate("setMode('sample');go('Device');openSection('Integrations')")
    page.get_by_role('button',name='Valid weather',exact=True).click();assert 'No forecast received yet' in screen.inner_text()
    screen.get_by_role('switch',name='Receive local weather').click();assert 'No forecast received yet' in screen.inner_text()
    page.get_by_role('button',name='Invalid weather',exact=True).click();assert 'No forecast received yet' in screen.inner_text()
    page.get_by_role('button',name='Valid weather',exact=True).click();assert '8 °C' in screen.inner_text()
    page.get_by_role('button',name='Invalid weather',exact=True).click();assert '8 °C' in screen.inner_text() and 'previous forecast kept' in page.locator('#weatherResult').inner_text()
    screen.get_by_role('switch',name='Receive local weather').click();assert '8 °C' in screen.inner_text()
    assert not errors,errors
    browser.close()
print('PASS: mock readback match/different/timeout, old displayed value while pending, duplicate guard, watch switch, valid/invalid forecast and opt-in cache preservation')
