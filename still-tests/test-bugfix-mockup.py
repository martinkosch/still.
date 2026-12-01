from pathlib import Path
from playwright.sync_api import sync_playwright
import os
root=Path(__file__).resolve().parents[1]
with sync_playwright() as pw:
    browser=pw.chromium.launch(executable_path=os.environ.get('CHROMIUM_PATH','/usr/bin/chromium'),headless=True,args=['--no-sandbox'])
    page=browser.new_page(viewport={'width':1050,'height':930})
    errors=[];page.on('pageerror',lambda e: errors.append(str(e)))
    page.set_content((root/'still-docs/mockup-dev5.2.7.html').read_text());page.wait_for_selector('h2')
    screen=page.locator('#screen');dlg=page.locator('#dialog')
    def inspect(root,target):
        plot=root.locator('.plot').first
        page.evaluate('(arg)=>updatePlot(arg[0],arg[1])',[plot.get_attribute('id'),target])
        return plot.locator('.plot-caption').inner_text(),plot.locator('.plot-value').inner_text()
    main=screen.locator('.plot').first
    chosen=inspect(screen,650)
    screen.get_by_role('button',name='Details',exact=True).first.click()
    assert dlg.locator('.plot-caption').inner_text()==chosen[0]
    assert dlg.locator('.plot-value').inner_text()==chosen[1]
    assert page.evaluate("document.querySelector('#dialog').contains(document.activeElement)")
    assert page.evaluate("document.querySelector('#screen').inert")
    for key in ['Tab']*9+['Shift+Tab']*9:
        page.keyboard.press(key);assert page.evaluate("document.querySelector('#dialog').contains(document.activeElement)")
    newer=inspect(dlg,900);assert main.locator('.plot-caption').inner_text()==newer[0]
    dlg.get_by_role('button',name='Close',exact=True).click();assert main.locator('.plot-value').inner_text()==newer[1]
    assert not page.evaluate("document.querySelector('#screen').inert")
    assert page.evaluate("document.activeElement.textContent.trim()")=='Details'
    screen.get_by_role('button',name='Previous day',exact=True).click();assert 'Latest recorded' in main.locator('.plot-caption').inner_text()
    # The sleep timeline uses the same cursor in compact and expanded views.
    page.evaluate("changeDay(0)")
    sleep=screen.locator('.sleepchart').first.locator('..');page.evaluate('(id)=>updatePlot(id,70)',sleep.get_attribute('id'))
    sleepCaption=sleep.locator('.plot-caption').inner_text();screen.get_by_role('button',name='Details',exact=True).last.click()
    assert dlg.locator('.sleepchart').first.locator('..').locator('.plot-caption').inner_text()==sleepCaption
    dlg.get_by_role('button',name='Close',exact=True).click()
    page.evaluate("go('History')");assert 'Today (partial)' in screen.locator('.plot-caption').first.inner_text()
    screen.get_by_role('button',name='Previous period',exact=True).click();selected=inspect(screen,1)
    screen.get_by_role('button',name='Details',exact=True).first.click();assert dlg.locator('.plot-caption').inner_text()==selected[0]
    dlg.locator('.plot-reset').click();dlg.get_by_role('button',name='Close',exact=True).click();assert not screen.locator('.plot-reset').first.is_visible()
    # A missing heart sample inside an otherwise recorded workout breaks the line.
    chart=page.evaluate("workoutChart({seconds:30},[{at:0,segment:0,values:{heart:100}},{at:10,segment:0,values:{speed:1}},{at:20,segment:0,values:{heart:140}}],'heart').html")
    assert '<polyline' not in chart and chart.count('<circle')==3,chart # two markers and cursor dot
    assert not errors,errors
    browser.close()
print('PASS: shared day/history/sleep selection, focus trap and restore, date reset, partial label, missing workout line break')
