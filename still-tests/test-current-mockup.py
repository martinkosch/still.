from pathlib import Path
from playwright.sync_api import sync_playwright
import os
p=Path(__file__).resolve().parents[1]/'still-docs'/'mockup-dev5.2.7.html'
with sync_playwright() as pw:
    browser=pw.chromium.launch(executable_path=os.environ.get('CHROMIUM_PATH','/usr/bin/chromium'),headless=True,args=['--no-sandbox'])
    page=browser.new_page(viewport={'width':1050,'height':930})
    errors=[];page.on('pageerror',lambda e: errors.append(str(e)))
    page.set_content(p.read_text());page.wait_for_selector('h2')
    assert page.locator('h2').inner_text()=='Your day.'
    assert 'Sleeping respiratory rate' in page.locator('#screen').inner_text()
    assert 'Skin temperature deviation' not in page.locator('#screen').inner_text()
    assert 'Additional sleep' in page.locator('#screen').inner_text()
    assert page.evaluate("dailyValue('sleep',0)===asleepMinutes(sleepData(0))+28")
    assert 'Recorded ' in page.locator('.metric-grid').inner_text()
    page.evaluate("metricDetail('sleep')")
    assert page.locator('#dialog .sleepchart').count()==2
    assert 'stage unspecified' in page.locator('#dialog').inner_text()
    assert 'Deep · Not reported' in page.locator('#dialog').inner_text()
    page.get_by_role('button',name='Close',exact=True).click()
    first=page.locator('.plot').first
    initial=first.locator('.plot-value').inner_text(); svg=first.locator('svg');r=svg.bounding_box()
    page.mouse.move(r['x']+r['width']*.1,r['y']+r['height']*.5);page.mouse.down();page.mouse.move(r['x']+r['width']*.43,r['y']+r['height']*.5,steps=12);page.mouse.up()
    assert 'Recorded' in first.locator('.plot-caption').inner_text(),first.locator('.plot-caption').inner_text()
    assert first.locator('.plot-reset').is_visible();first.locator('.plot-reset').click();assert first.locator('.plot-value').inner_text()==initial
    page.get_by_role('button',name='Previous day',exact=True).click();assert page.evaluate('state.day')==-1
    assert 'Additional sleep' not in page.locator('#screen').inner_text()
    assert first.locator('.plot-value').inner_text()==page.evaluate("metricFormat('heart', dailyValue('heart',-1))")
    page.locator('#screen').evaluate('(e)=>e.scrollTop=e.scrollHeight');sleep=page.locator('#screen .sleepchart');sleep.scroll_into_view_if_needed();sleep.click(position={'x':40,'y':20});assert 'min' in sleep.locator('..').locator('.plot-caption').inner_text()
    page.evaluate("go('History')");assert page.evaluate('state.day')==-1;assert '30 Nov' in page.locator('.periodnav').inner_text()
    page.get_by_role('button',name='Previous period',exact=True).click();assert '23 Nov' in page.locator('.periodnav').inner_text()
    assert 'Total sleep' in page.locator('#screen').inner_text() and 'Skin temperature deviation' not in page.locator('#screen').inner_text()
    first=page.locator('.plot').first;svg=first.locator('svg');r=svg.bounding_box();page.mouse.click(r['x']+r['width']*.5,r['y']+r['height']*.5)
    assert first.locator('.plot-value').inner_text()=='—';assert 'No recorded value' in first.locator('.plot-caption').inner_text()
    svg.focus();page.keyboard.press('ArrowRight');assert '27 Nov' in first.locator('.plot-caption').inner_text();assert first.locator('.plot-value').inner_text()!='—'
    page.get_by_role('button',name='Month',exact=True).click();assert 'November 2026' in page.locator('.periodnav').inner_text()
    assert page.evaluate('calendarPeriod().days')==30
    page.get_by_role('button',name='Year',exact=True).click();assert page.evaluate('calendarPeriod().days')==365
    page.get_by_role('button',name='Details',exact=True).first.click();assert page.get_by_role('dialog').is_visible();assert page.locator('#dialog .plot').count()==1;page.get_by_role('button',name='Close',exact=True).click()
    page.evaluate("go('Today')");assert page.evaluate('state.day')==-1
    page.evaluate("go('Device')");assert 'Your watch.' in page.locator('h2').inner_text();page.get_by_role('button',name='Integrations',exact=True).click();page.get_by_role('switch',name='Receive local weather').click();page.evaluate('deliverMockWeather(true)');assert '8 °C' in page.locator('#screen').inner_text()
    page.evaluate("setMode('empty');go('Today')");assert 'No watch paired' in page.locator('#screen').inner_text() and page.locator('#screen .plot-value').count()==0
    assert not errors,errors
    mobile=browser.new_page(viewport={'width':390,'height':844},has_touch=True,is_mobile=True,device_scale_factor=1)
    mobile.on('pageerror',lambda e:errors.append(str(e)));mobile.set_content(p.read_text());mobile.wait_for_selector('.scrubplot');assert mobile.locator('.phone').bounding_box()['width']==390
    svg=mobile.locator('.scrubplot').first;r=svg.bounding_box();mobile.touchscreen.tap(r['x']+r['width']*.45,r['y']+r['height']*.5);assert mobile.locator('.plot-reset').first.is_visible();assert 'Recorded' in mobile.locator('.plot-caption').first.inner_text()
    assert not errors,errors
    browser.close()
print('PASS: desktop chart drag, reset, date independence, date-specific data, sleep segments, calendar navigation, missing date, keyboard selection, details, grouped Device and mobile touch')
