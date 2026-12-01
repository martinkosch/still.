#!/usr/bin/env python3
# SPDX-License-Identifier: AGPL-3.0-or-later
from pathlib import Path
from playwright.sync_api import sync_playwright
import json, os, re
root=Path(__file__).resolve().parents[1]
mockup=(root/'still-docs/mockup-dev5.4.html').read_text()
kt=(root/'app/src/main/java/org/still/companion/EvidenceReferences.kt').read_text()
with sync_playwright() as pw:
    browser=pw.chromium.launch(executable_path=os.environ.get('CHROMIUM_PATH','/usr/bin/chromium'),headless=True,args=['--no-sandbox'])
    page=browser.new_page(viewport={'width':390,'height':844},has_touch=True,is_mobile=True,device_scale_factor=1)
    errors=[];page.on('pageerror',lambda e: errors.append(str(e)))
    page.set_content(mockup);page.wait_for_selector('h2')
    screen=page.locator('#screen');dlg=page.locator('#dialog')
    for sex,name in [('male','friendMen'),('female','friendWomen')]:
        block=kt.split(f'private val {name} = listOf(',1)[1].split('))',1)[0]+')'
        expected=[[float(a),float(b),float(c)] for a,b,c in re.findall(r'Triple\(([\d.]+),([\d.]+),([\d.]+)\)',block)]
        assert page.evaluate(f'friendQuartiles.{sex}')==expected and len(expected)==7
    page.evaluate("metricDetail('vo2')")
    assert 'Review age and reference sex' in dlg.inner_text()
    assert 'Middle 50%' not in dlg.inner_text()
    dlg.get_by_role('button',name='Profile',exact=True).tap()
    assert dlg.get_by_role('button',name='Use these details').is_disabled()
    dlg.get_by_role('button',name='Edit watch profile').tap()
    dlg.locator('#profileBirth').fill('1996-11-25');dlg.locator('#profileSex').select_option('male')
    dlg.locator('#profile-height').fill('180');dlg.locator('#profile-weight').fill('75');dlg.locator('#profile-step').fill('80')
    dlg.get_by_role('button',name='Save',exact=True).tap()
    assert '25 Nov 1996' in dlg.inner_text() and '180 cm' in dlg.inner_text()
    assert 'not personalized' in dlg.inner_text()
    assert page.evaluate('friendReference(dateObj(0))') is None
    dlg.screenshot(path='/mnt/data/still-dev5.4-profile-preview.png')
    dlg.get_by_role('button',name='Use these details').tap()
    page.evaluate("metricDetail('vo2')")
    assert 'Men · 30–39 years' in dlg.inner_text() and '38.6' in dlg.inner_text() and '31.3–46.5' in dlg.inner_text()
    assert not dlg.locator('.method-body').is_visible()
    dlg.get_by_role('button',name='Source & method').tap();assert '10.1016/j.mayocp.2021.08.020' in dlg.locator('.method-body').inner_text()
    dlg.get_by_role('button',name='Hide source & method').tap()
    dlg.screenshot(path='/mnt/data/still-dev5.4-vo2-preview.png')
    plot=dlg.locator('.plot').first
    page.evaluate('(id)=>updatePlot(id,600)',plot.get_attribute('id'))
    assert 'Select a recorded estimate' in dlg.inner_text() and 'Middle 50%' not in dlg.inner_text()
    page.evaluate('(id)=>resetPlot(id)',plot.get_attribute('id'));assert '38.6' in dlg.inner_text()
    dlg.get_by_role('button',name='Close',exact=True).tap()
    page.evaluate("go('History');changeHistory(-1);changeHistory(-1);metricDetail('vo2')")
    # The 21 November estimate precedes the sample profile's 30th birthday.
    assert 'Men · 20–29 years' in dlg.inner_text() and '45.4' in dlg.inner_text(),dlg.inner_text()
    dlg.get_by_role('button',name='Close',exact=True).tap()
    page.evaluate("go('Today');metricDetail('sleep')")
    assert '7 or more' in dlg.inner_text() and '18–60 years' in dlg.inner_text()
    dlg.get_by_role('button',name='Close',exact=True).tap()
    page.evaluate("metricDetail('steps')");assert '7,000' in dlg.inner_text() and 'not a mandatory target' in dlg.inner_text()
    dlg.get_by_role('button',name='Close',exact=True).tap()
    page.evaluate("metricDetail('intensity')");assert '150–300' in dlg.inner_text() and 'not verified to match' in dlg.inner_text()
    dlg.get_by_role('button',name='Close',exact=True).tap()
    vitals=screen.locator('details.measurement-group').filter(has=page.locator('summary strong',has_text='Vitals'))
    vitals.locator('summary').tap()
    vital=vitals.get_by_role('button',name='Sleeping heart rate',exact=False);vital.tap()
    band=vitals.locator('#night-trend-heart');assert band.is_visible() and band.locator('.reference-band').count()==1
    p=band.locator('.plot');id=p.get_attribute('id');series=page.evaluate('(id)=>plotRegistry.get(id).points',id)
    assert all(x['v']==page.evaluate('(i)=>nightValues(i-28).heart.v',x['at']) for x in series)
    assert len(series)==page.evaluate("Array.from({length:29},(_,i)=>nightValues(i-28).heart).filter(Boolean).length")
    assert 'not a separate range for each earlier date' in band.inner_text()
    page.evaluate('(id)=>updatePlot(id,24)',id);assert 'No recorded value' in p.locator('.plot-caption').inner_text()
    page.evaluate('(id)=>resetPlot(id)',id);assert 'Today (partial)' not in p.locator('.plot-caption').inner_text()
    band.screenshot(path='/mnt/data/still-dev5.4-night-trend-preview.png')
    vitals.get_by_role('button',name='Sleeping HRV',exact=False).tap();assert not band.is_visible()
    page.evaluate("go('Device');openSection('App settings')")
    screen.get_by_role('button',name='Profile',exact=False).tap()
    dlg.get_by_role('button',name='Stop personalized comparisons').tap();assert 'not personalized' in dlg.inner_text()
    dlg.get_by_role('button',name='Close',exact=True).tap()
    page.evaluate("go('Today');metricDetail('vo2')");assert 'Review age and reference sex' in dlg.inner_text()
    assert not errors,errors
    browser.close()
print('PASS: reviewed profile flow, no defaults, native/preview quartile parity, selection-linked reference dates, missing estimates, guidance, expandable overnight trend bands and mobile input')
