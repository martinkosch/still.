from pathlib import Path
from playwright.sync_api import sync_playwright
import os
root=Path(__file__).resolve().parents[1]
with sync_playwright() as pw:
    browser=pw.chromium.launch(executable_path=os.environ.get('CHROMIUM_PATH','/usr/bin/chromium'),headless=True,args=['--no-sandbox'])
    page=browser.new_page(viewport={'width':1050,'height':930})
    errors=[];page.on('pageerror',lambda e: errors.append(str(e)))
    page.set_content((root/'still-docs/mockup-dev5.2.4.html').read_text());page.wait_for_selector('h2')
    screen=page.locator('#screen');dlg=page.locator('#dialog')
    page.get_by_role('button',name='First run',exact=True).click()
    assert 'Set up your watch.' in screen.inner_text() and not page.locator('#bottom').is_visible()
    page.locator('.phone').screenshot(path='/mnt/data/still-dev5.2.4-setup-preview.png')
    screen.get_by_role('button',name='Pair a watch',exact=True).click();assert 'Existing Gadgetbridge screen' in dlg.inner_text();page.evaluate('closeDialog()');assert 'Set up your watch.' in screen.inner_text()
    screen.get_by_role('button',name='Restore a backup',exact=True).click();assert 'authentication keys' in dlg.inner_text();page.evaluate('closeDialog()')
    screen.get_by_role('button',name='Browse app',exact=True).click();assert page.locator('#bottom').is_visible() and 'No watch paired' in screen.inner_text()
    screen.get_by_role('button',name='Go to Device',exact=True).click();assert 'Pair a watch' in screen.inner_text()
    page.get_by_role('button',name='Loading',exact=True).click();assert 'Loading watch' in screen.inner_text() and screen.get_by_role('button',name='Pair a watch',exact=True).count()==0
    page.evaluate("go('Today')");assert 'Loading' in screen.inner_text() and 'No watch' not in screen.inner_text()
    page.get_by_role('button',name='Sample data',exact=True).click();page.evaluate("go('Device')")
    assert 'Last data report' in screen.inner_text();screen.get_by_role('button',name='Sync now',exact=True).click()
    assert 'Sync requested' in screen.inner_text() and screen.get_by_role('button',name='Sync now',exact=True).is_disabled()
    page.wait_for_function("state.busy===true");assert 'Fetching activity data' in screen.inner_text();page.locator('.phone').screenshot(path='/mnt/data/still-dev5.2.4-sync-preview.png')
    page.evaluate("go('History')");assert 'Connected' in screen.inner_text()
    page.wait_for_function("state.busy===false && state.pending===null");page.evaluate("go('Device')");assert '20:09' in screen.inner_text() and 'successful' not in screen.inner_text().lower()
    page.get_by_role('button',name='Two watches',exact=True).click();assert 'Choose a watch' in screen.inner_text() and screen.get_by_role('button',name='Sync now',exact=True).count()==0
    screen.get_by_role('button',name='Second watch',exact=True).click();assert 'Disconnected' in screen.inner_text()
    page.evaluate("go('Today')");assert screen.locator('.plot-value').first.inner_text()=='—';assert 'Disconnected' in screen.inner_text()
    page.evaluate("go('Device')");assert page.evaluate('state.selected')=='other'
    screen.get_by_role('button',name='Advanced',exact=True).click();screen.get_by_role('button',name='Forget watch and delete local data',exact=True).click();assert 'Forget Second watch?' in dlg.inner_text();dlg.get_by_role('checkbox',name='I understand the local data loss and unpairing.').check();dlg.get_by_role('button',name='Forget and delete',exact=True).click();page.evaluate("go('Device')");assert page.evaluate('state.selected') is None and 'Choose a watch' in screen.inner_text() and screen.get_by_role('button',name='Second watch',exact=True).count()==0
    assert not errors,errors
    browser.close()
print('PASS: first-run, cancel/restore/browse, no premature pair, loading, pending and busy sync, completion display, independent watch identity, explicit reselection')
