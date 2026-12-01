#!/usr/bin/env python3
"""Pixel/geometry QA on the real captured UI layout, not on design mockups."""
from pathlib import Path
from PIL import Image, ImageDraw, ImageFont
import json, math, os
R=Path(__file__).resolve().parents[1]; A=R/'dashboards/assets/466x466-active-2-round'; F=Path(os.environ.get('STILL_FONT_DIR','/usr/share/fonts/opentype/inter'))
def font(size): return ImageFont.truetype(str(F/'InterDisplay-Regular.otf'),size)
def ink(im): return im.getchannel('A').point(lambda p:255 if p>=16 else 0).getbbox()
def image_bounds(asset,x,y):
    a=Image.open(asset).convert('RGBA'); b=ink(a);assert b,asset
    return (x+b[0],y+b[1],x+b[2],y+b[3]),a.size

def text_bounds(p):
    f=font(p['text_size']);t=p['text']; im=Image.new('RGBA',(p['w'],p['h']));d=ImageDraw.Draw(im);b=f.getbbox(t)
    d.text((p['w']/2-d.textlength(t,font=f)/2,p['h']/2-(b[3]-b[1])/2-b[1]),t,font=f,fill='white');b=ink(im)
    assert d.textlength(t,font=f)<=p['w'],p
    assert b,p
    return tuple(v+p['x' if i%2==0 else 'y'] for i,v in enumerate(b)),(p['w'],p['h'])

def on_circle(b):
    return all((x-233)**2+(y-233)**2<=233**2 for x in [b[0],b[2]] for y in [b[1],b[3]])

count=pair_count=0;min_gap=999;max_delta=0
for file in sorted((R/'tests/dashboard-snapshots').glob('*.json')):
    prev=None
    for r in json.loads(file.read_text()):
        if not r.get('rowMoved'):prev=None;continue
        p=r['params']; b,sz=image_bounds(A/p['src'],p['x'],p['y']) if r['kind']=='IMG' else text_bounds(p)
        cy=p['y']+sz[1]/2; inkcy=(b[1]+b[3])/2
        assert on_circle(b),(file.name,b,p)
        assert abs(inkcy-cy)<=6,(file.name,b,p)
        count+=1
        if prev and abs(cy-prev[0])<=1 and p['x']>=prev[1]:
            gap=b[0]-prev[2][2];delta=abs(inkcy-(prev[2][1]+prev[2][3])/2)
            assert gap>=5,(file.name,p,gap)
            assert delta<=7,(file.name,p,delta)
            min_gap=min(min_gap,gap);max_delta=max(max_delta,delta);pair_count+=1
        prev=(cy,p['x'],b)
# Native face assets are optically centered underneath the corresponding metric;
# Everyday uses left-aligned text image cells in reserved columns.
native_checks=0
for name in ['health','home','everyday']:
    root=R/'faces'/name; assets=root/'assets/466x466-active-2-round'; layout=json.loads((root/'layout.json').read_text())
    for icon,key,max_value in [('heart','pulse','250'),('steps','steps','99999')] if name!='everyday' else [('battery','battery','100'),('heart','pulse','250')]:
        ip=next(w['params'] for w in layout if w['params'].get('src')==f'icons/{icon}.png');m=next(w for w in layout if w['kind']=='TEXT_IMG' and w['params']['font_array'][0].startswith(f'metric/{key}/'));p=m['params'];ib,sz=image_bounds(assets/ip['src'],ip['x'],ip['y'])
        paths=[p['font_array'][int(c)] for c in max_value]+([p['unit_en']] if 'unit_en' in p else []); widths=[Image.open(assets/f).width for f in paths];assert sum(widths)<=p['w'];x=p['x']+(p['w']-sum(widths))/2 if p['align_h']=='@align.CENTER_H' else p['x'];boxes=[]
        for f,w in zip(paths,widths):b,_=image_bounds(assets/f,x,p['y']);boxes.append(b);x+=w
        mb=(min(b[0] for b in boxes),min(b[1] for b in boxes),max(b[2] for b in boxes),max(b[3] for b in boxes));assert on_circle(ib) and on_circle(mb),(name,ib,mb)
        assert mb[0]-ib[2]>=5 and abs((mb[1]+mb[3]-ib[1]-ib[3])/2)<=3,(name,ib,mb)
        native_checks+=1
print(f'PASS: {count} dynamic icon-row elements fit the circle, {pair_count} adjacent ink gaps (minimum {min_gap:g}px, maximum center difference {max_delta:g}px), {native_checks} native-face max-value icon/metric pairs.')
