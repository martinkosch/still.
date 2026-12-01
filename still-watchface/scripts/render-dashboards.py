#!/usr/bin/env python3
"""Render actual widget state from the host tests. Device native text may differ."""
import json,sys,os
from pathlib import Path
from PIL import Image,ImageDraw,ImageFont
R=Path(__file__).resolve().parents[1]; A=R/'dashboards/assets/466x466-active-2-round'; P=R/'previews'; S=466
F=Path(os.environ.get('STILL_FONT_DIR','/usr/share/fonts/opentype/inter'))
def font(n,weight='Regular'):
    p=F/f'InterDisplay-{weight}.otf'; return ImageFont.truetype(str(p),n) if p.exists() else ImageFont.truetype('DejaVuSans.ttf',n)
def col(n):return '#'+f'{n:06x}'
def render(name,locale='en',scenario='normal',mode='widget'):
    records=json.loads((R/'tests/dashboard-snapshots'/f'{name}-{locale}-{scenario}-{mode}.json').read_text()); im=Image.new('RGB',(S,S),'#070c09'); d=ImageDraw.Draw(im)
    for r in records:
        k=r['kind'];p=r['params'];x,y=p['x'],p['y']
        if k=='FILL_RECT':d.rectangle((x,y,x+p['w']-1,y+p['h']-1),fill=col(p['color']))
        elif k=='IMG':
            a=Image.open(A/p['src']).convert('RGBA');im.paste(a,(x,y),a)
        elif k=='TEXT':
            text=str(p.get('text',''));f=font(p['text_size']);w=p['w'];h=p['h'];
            # Match ELLIPSIS behavior rather than fitting/rewrapping data invisibly.
            if d.textlength(text,font=f)>w:
                print(f'ELLIPSIS {name}/{locale}/{scenario}/{mode}: {text} ({d.textlength(text,font=f):.0f}>{w})')
                while text and d.textlength(text+'…',font=f)>w:text=text[:-1]
                text+='…'
            if text:
                # draw centered visible glyph bounds, within the widget rectangle
                b=f.getbbox(text);tx=x+w/2-d.textlength(text,font=f)/2;ty=y+h/2-(b[3]-b[1])/2-b[1]
                d.text((tx,ty),text,font=f,fill=col(p['color']))
        elif k=='CANVAS':
            for v in r['draw']:
                if v['op']=='line':d.line((x+v['x1'],y+v['y1'],x+v['x2'],y+v['y2']),fill=col(v['color']),width=v['line_width'])
                else:d.point((x+v['x'],y+v['y']),fill=col(v['color']))
    return im
for k in ['pulse','outside','vitals','sleep']:
    for l in ['en','de']:
        for s in ['normal','missing','stale','12h']:
            im=render(k,l,s);im.save(P/f'dashboard-{k}-{l}-{s}.png')
            if s=='normal':im.save(A/f'{k}_{"en-US" if l=="en" else "de-DE"}.png');
            if s=='normal' and l=='en':im.save(A/f'{k}.png')
        for s in ['normal','missing','stale']:render(k,l,s,'detail').save(P/f'detail-{k}-{l}-{s}.png')
        if k=='pulse':
            for s in ['normal','missing','stale']:
                for r in ['1h','6h','day']:render(k,l,s+'-'+r,'detail').save(P/f'detail-pulse-{l}-{s}-{r}.png')
    render('index','en','normal','detail').save(P/'dashboards-menu.png')
for k in ['outside-forecast','vitals-trends','sleep-week']:
    for l in ['en','de']:
        for s in ['normal','missing','stale']:render(k,l,s,'detail').save(P/f'detail-{k}-{l}-{s}.png')
# Additional regression views for missing, delayed, isolated and zero apparent-temperature samples.
for l in ['en','de']:
    for s in ['no-feels','delayed-feels','single-feels','zero-feels']:
        render('outside-forecast',l,s,'detail').save(P/f'detail-outside-forecast-{l}-{s}.png')
# Wide-value and native measurement fallback alignment scenarios.
for l in ['en','de']:
    for k in ['pulse','outside','vitals','sleep']:
        for case in ['wide','fallback']:
            render(k,l,case).save(P/f'dashboard-{k}-{l}-{case}.png')
    for k in ['pulse','outside','vitals','sleep','outside-forecast']:
        for case in ['wide','fallback']:
            render(k,l,case,'detail').save(P/f'detail-{k}-{l}-{case}.png')
# Main four-screen design overview. Same circular masks as the display.
W,H=2057,765;sheet=Image.new('RGB',(W,H),'#151F19');d=ImageDraw.Draw(sheet)
def text(x,y,t,size,color='#DBE6D9',weight='Regular',anchor='la'):d.text((x,y),t,font=font(size,weight),fill=color,anchor=anchor)
def circle(im,x,y,size):
    im=im.resize((size,size),Image.Resampling.LANCZOS);mask=Image.new('L',(size*3,size*3));ImageDraw.Draw(mask).ellipse((0,0,size*3-1,size*3-1),fill=255);mask=mask.resize((size,size),Image.Resampling.LANCZOS)
    d.ellipse((x-8,y-8,x+size+7,y+size+7),fill='#AEB4AF');d.ellipse((x-3,y-3,x+size+2,y+size+2),fill='#353C37');sheet.paste(im,(x,y),mask)
text(64,39,'still.',56,weight='Medium');text(64,115,'HOME  /  SWIPEABLE DASHBOARDS',22,'#91B69A','Medium');text(1993,51,'ACTIVE 2 ROUND',20,'#91B69A','Regular','ra')
items=[('home.png','Home','Time · weather · pulse · steps'),('dashboard-pulse-en-normal.png','Pulse','Heart rate history · daily range'),('dashboard-outside-en-normal.png','Outside','Weather · wind · rain'),('dashboard-vitals-en-normal.png','Vitals','HRV · SpO₂ · stress · sleep'),('dashboard-sleep-en-normal.png','Sleep','Duration · sleep stages · score')]
for i,(file,name,sub) in enumerate(items):
    x=62+i*397;circle(Image.open(P/file),x,214,346);text(x+173,589,name,28,weight='Medium',anchor='ma');text(x+173,627,sub,18,'#91B69A',anchor='ma')
    if i<4:text(x+372,380,'›',28,'#91B69A',anchor='mm')
text(64,714,'Native watchface  +  4 secondary widgets',18,'#91B69A');text(1993,714,'466 × 466  ·  local mock preview / illustrative values',18,'#91B69A',anchor='ra')
sheet.save(P/'dashboards-collection.png')

# Extended detail pages overview: all seven pages plus two alternative Pulse windows.
W,H=1390,1610;sheet=Image.new('RGB',(W,H),'#151F19');d=ImageDraw.Draw(sheet)
text(56,32,'still. / details',50,weight='Medium');text(56,100,'ACTIVE 2 ROUND · DETAIL PAGES',20,'#91B69A','Medium');text(W-56,50,'0.2.8',20,'#91B69A',anchor='ra')
items=[('pulse-en-normal-day','Pulse · day'),('pulse-en-normal-1h','Pulse · last hour'),('pulse-en-normal-6h','Pulse · last 6h'),('outside-en-normal','Outside · overview'),('outside-forecast-en-normal','Outside · 12h forecast'),('vitals-en-normal','Vitals · measurements'),('vitals-trends-en-normal','Vitals · night trends'),('sleep-en-normal','Sleep · last night'),('sleep-week-en-normal','Sleep · seven nights')]
for i,(file,name) in enumerate(items):
    x=69+(i%3)*450;y=157+(i//3)*465;circle(Image.open(P/f'detail-{file}.png'),x,y,352);text(x+176,y+377,name,24,weight='Medium',anchor='ma')
text(56,H-42,'Host-rendered source previews · synthetic data · gaps indicate missing readings',18,'#91B69A')
sheet.save(P/'details-collection.png')
