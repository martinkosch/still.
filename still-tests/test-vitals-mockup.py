#!/usr/bin/env python3
# SPDX-License-Identifier: AGPL-3.0-or-later
from pathlib import Path
from playwright.sync_api import sync_playwright
import os
root=Path(__file__).resolve().parents[1]
mockup=(root/'still-docs/mockup-dev5.3.html').read_text()
with sync_playwright() as pw:
    browser=pw.chromium.launch(executable_path=os.environ.get('CHROMIUM_PATH','/usr/bin/chromium'),headless=True,args=['--no-sandbox'])
    page=browser.new_page(viewport={'width':390,'height':844},has_touch=True,is_mobile=True,device_scale_factor=1)
    errors=[];page.on('pageerror',lambda e: errors.append(str(e)))
    page.set_content(mockup);page.wait_for_selector('h2')
    screen=page.locator('#screen');dlg=page.locator('#dialog')
    def section(title): return screen.locator('details.measurement-group').filter(has=page.locator('summary strong',has_text=title))
    vitals=section('Vitals');more=section('More measurements')
    assert vitals.count()==1 and more.count()==1
    assert not vitals.locator('.fold-body').is_visible() and not more.locator('.fold-body').is_visible()
    vitals.locator('summary').tap();assert vitals.locator('.fold-body').is_visible()
    assert 'Sleeping heart rate' in vitals.inner_text() and 'prior nights' in vitals.inner_text()
    assert page.evaluate("nightValues(0).sleep.v===asleepMinutes(sleepData(0))")
    assert page.evaluate("Object.keys(nightValues(-4)).length===0")
    assert page.evaluate("Object.values(nightValues(0)).every(x=>Number.isFinite(x.v))")
    vitals.screenshot(path='/mnt/data/still-dev5.3-vitals-preview.png')
    vitals.locator('summary').tap();more.locator('summary').tap()
    assert 'VO₂ max estimate' in more.inner_text()
    more.get_by_role('button',name='VO₂ max estimate',exact=False).tap()
    assert 'Watch workout VO₂ max estimate' in dlg.inner_text()
    dlg.get_by_role('button',name='Close',exact=True).tap()
    page.evaluate("metricDetail('sleep')")
    assert 'Recorded sleep efficiency' in dlg.inner_text() and 'Recorded awakenings' in dlg.inner_text()
    dlg.get_by_role('button',name='Close',exact=True).tap()
    page.evaluate("go('History')")
    fitness=section('Fitness & activity');sleep=section('Sleep & temperature')
    assert not fitness.locator('.fold-body').is_visible() and not sleep.locator('.fold-body').is_visible()
    fitness.locator('summary').tap();assert fitness.locator('.plot').count()==3
    assert 'VO₂ max estimate' in fitness.inner_text()
    fitness.screenshot(path='/mnt/data/still-dev5.3-fitness-preview.png')
    page.evaluate('showWorkoutHistory()');dlg.get_by_role('button',name='Outdoor running',exact=False).first.tap()
    summary=dlg.locator('details.measurement-group');assert not summary.locator('.fold-body').is_visible()
    summary.locator('summary').tap();assert 'Aerobic training effect' in summary.inner_text()
    assert 'VO₂ max estimate' in summary.inner_text();summary.locator('summary').focus()
    page.keyboard.press('Tab');assert page.evaluate("document.querySelector('#dialog').contains(document.activeElement)")
    dlg.get_by_role('button',name='Close',exact=True).tap()
    page.evaluate("go('Today');state.day=-4;render()")
    vitals=section('Vitals');vitals.locator('summary').tap()
    assert 'Not enough recorded sleep' in vitals.inner_text() and section('More measurements').count()==0
    assert not errors,errors
    browser.close()
print('PASS: collapsed supplemental groups, date-specific sleep references, missing data, workout statistics, linked history charts, mobile interaction and focus')
