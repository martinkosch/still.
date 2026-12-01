#!/usr/bin/env python3
# SPDX-License-Identifier: AGPL-3.0-or-later
"""Deterministic browser tests for workout and stress UI; not Android/hardware tests."""
from pathlib import Path
from playwright.sync_api import sync_playwright
import os
import tempfile
root=Path(__file__).resolve().parents[1]
mockup=(root/'still-docs/mockup-dev5.2.7.html').read_text()
preview_dir=Path(os.environ.get('STILL_PREVIEW_DIR', tempfile.gettempdir()))
preview_dir.mkdir(parents=True,exist_ok=True)
with sync_playwright() as pw:
    browser=pw.chromium.launch(executable_path=os.environ.get('CHROMIUM_PATH','/usr/bin/chromium'),headless=True,args=['--no-sandbox'])
    page=browser.new_page(viewport={'width':1050,'height':930})
    errors=[];page.on('pageerror',lambda e: errors.append(str(e)))
    page.set_content(mockup);page.wait_for_selector('h2')
    screen=page.locator('#screen');dialog=page.locator('#dialog')
    stress=screen.locator('.metric-grid .panel').filter(has_text='Stress')
    assert stress.count()==1 and '/100' in stress.inner_text()
    stress.click();assert dialog.locator('[data-timeline]').count()==1
    assert 'Watch stress samples' in dialog.inner_text()
    svg=dialog.locator('[data-timeline]');svg.focus();page.keyboard.press('Home');assert 'Recorded' in dialog.locator('.plot-caption').inner_text()
    page.get_by_role('button',name='Close',exact=True).click()
    page.evaluate("go('History')")
    assert 'Stress · latest daily' in screen.inner_text()
    page.get_by_role('button',name='Workouts Recorded sessions in this period').click()
    assert '30 Nov' in dialog.inner_text() and dialog.locator('.workout-list .settingrow').count()==1
    dialog.get_by_role('button',name='Outdoor running',exact=False).click()
    assert dialog.locator('[data-workout-chart]').count()==3
    def synchronized(at=None):
        clocks=dialog.locator('[data-workout-chart]').evaluate_all('(xs)=>xs.map(x=>x.getAttribute("aria-valuenow"))')
        assert len(set(clocks))==1,clocks
        xs=dialog.locator('.workout-cursor').evaluate_all('(xs)=>xs.map(x=>x.getAttribute("x1"))')
        assert len(set(xs))==1,xs
        if at is not None:assert clocks[0]==str(at),(clocks,at)
    def drag(chart,f1,f2):
        chart.scroll_into_view_if_needed();box=chart.bounding_box();x=box['x'];y=box['y']+box['height']*.5;w=box['width']
        page.mouse.move(x+w*f1,y);page.mouse.down();page.mouse.move(x+w*f2,y,steps=9);page.mouse.up()
    # Pointer drag on first chart and second chart, shared x-axis and all cursor values.
    drag(dialog.locator('[data-workout-chart="heart"]'),.14,.30);synchronized()
    assert 'No sample' not in dialog.locator('[data-workout-field="speed"] .workout-value').inner_text()
    drag(dialog.locator('[data-workout-chart="speed"]'),.7,.63);synchronized()
    # Explicit fixture times cover missing fields, missing entire time region, and a real zero speed.
    page.evaluate('selectWorkoutPoint(650)');synchronized(650)
    assert dialog.locator('[data-workout-field="heart"] .workout-value').inner_text()=='— · No sample'
    assert 'km/h' in dialog.locator('[data-workout-field="speed"] .workout-value').inner_text()
    page.evaluate('selectWorkoutPoint(930)');synchronized(930)
    assert dialog.locator('#workoutGap').is_visible()
    assert dialog.locator('.workout-value').all_inner_texts()==['— · No sample']*3
    page.evaluate('selectWorkoutPoint(1040)');synchronized(1040)
    assert dialog.locator('[data-workout-field="speed"] .workout-value').inner_text()=='0.0 km/h'
    elevation=dialog.locator('[data-workout-chart="elevation"]');elevation.focus();page.keyboard.press('ArrowRight');synchronized(1045)
    page.keyboard.press('Home');synchronized(0);page.keyboard.press('End');synchronized(2040)
    # Inspect point that gives a visible crosshair across multiple charts in preview.
    page.evaluate('selectWorkoutPoint(650)');dialog.evaluate('(e)=>e.scrollTop=245')
    page.locator('.phone').screenshot(path=str(preview_dir/'still-dev5.2.6-workout-preview.png'))
    dialog.get_by_role('button',name='Back to workouts',exact=True).click();assert dialog.locator('.workout-list .settingrow').count()==1
    dialog.get_by_role('button',name='Close',exact=True).click()
    page.get_by_role('button',name='Previous period',exact=True).click();page.get_by_role('button',name='Workouts Recorded sessions in this period').click()
    assert '23 Nov' in dialog.inner_text() and 'Strength training' in dialog.inner_text()
    dialog.get_by_role('button',name='Strength training',exact=False).click();assert 'No supported timeline samples recorded' in dialog.inner_text() and dialog.locator('[data-workout-chart]').count()==0
    dialog.get_by_role('button',name='Full workout details',exact=True).click();assert 'Existing Gadgetbridge screen' in dialog.inner_text()
    dialog.get_by_role('button',name='Back',exact=True).click()
    # Annual list pages, no accidental leakage after watch switch.
    page.get_by_role('button',name='Year',exact=True).click();page.get_by_role('button',name='Workouts Recorded sessions in this period').click()
    assert dialog.locator('.workout-list .settingrow').count()==50
    dialog.get_by_role('button',name='Next',exact=True).click();assert 'Page 2' in dialog.inner_text()
    page.evaluate("setMode('multi');selectMock('other');go('History')");page.get_by_role('button',name='Workouts Recorded sessions in this period').click();assert 'No recorded samples' in dialog.inner_text() and dialog.locator('.workout-list .settingrow').count()==0
    page.evaluate("setMode('sample');go('Today')");stress=screen.locator('.metric-grid .panel').filter(has_text='Stress');stress.scroll_into_view_if_needed();stress.click();page.locator('.phone').screenshot(path=str(preview_dir/'still-dev5.2.6-stress-preview.png'))
    assert not errors,errors
    mobile=browser.new_page(viewport={'width':390,'height':844},has_touch=True,is_mobile=True,device_scale_factor=1)
    mobile.on('pageerror',lambda e:errors.append(str(e)));mobile.set_content(mockup);mobile.evaluate("go('History');showWorkoutHistory();showWorkout(1)")
    chart=mobile.locator('[data-workout-chart="speed"]');chart.scroll_into_view_if_needed();r=chart.bounding_box();mobile.touchscreen.tap(r['x']+r['width']*.75,r['y']+r['height']*.5)
    times=mobile.locator('[data-workout-chart]').evaluate_all('(xs)=>xs.map(x=>x.getAttribute("aria-valuenow"))');assert len(set(times))==1 and times[0]!='2040',times
    assert not errors,errors;browser.close()
print('PASS: stress card and daily history, exact timestamp linked pointer/keyboard/touch selection, gap and missing fields, zero speed, summary-only records, calendar filtering, pagination, separate-watch empty state, legacy handoff')
