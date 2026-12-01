#!/usr/bin/env python3
"""Generate watch-compatible bitmap clock digits and original weather icons (no font files)."""
from pathlib import Path
import sys
sys.path.insert(0,str(Path(__file__).parent))
from generate import txt,drawasset,E,L,C,TARGET,SS,font,rgba,res
from PIL import ImageDraw, Image
R=Path(__file__).resolve().parents[1]; A=R/'dashboards/assets'/TARGET
(A/'clock').mkdir(parents=True,exist_ok=True); (A/'weather').mkdir(exist_ok=True)
# Home and the four widgets share the exact same native-size glyphs.
from generate import D
import json
style=D['dashboardStyle'];(R/'dashboards/shared/style.js').write_text('// Generated from shared/design.json.\nexport const STYLE = '+json.dumps(style)+';\n')
size,w,h=style['clockSize'],style['clockCell'],style['clockHeight'];cw=round(size*.19)
for i in range(10):
    f=font(size,'Light'); box=f.getbbox('0123456789'); im=rgba(w*SS,h*SS);d=ImageDraw.Draw(im);ch=str(i)
    d.text(((w*SS-d.textlength(ch,font=f))/2,(h*SS-(box[3]-box[1]))/2-box[1]),ch,font=f,fill=C['primary']);res(im).save(A/f'clock/{i}.png')
txt(w,h,'–',75,C['primary'],'Light').save(A/'clock/empty.png')
radius=max(2,size*.027);drawasset(cw,h,lambda d:[E(d,(cw/2-radius,h/2+dy-radius,cw/2+radius,h/2+dy+radius),fill=C['primary']) for dy in (-size*.16,size*.16)]).save(A/'clock/colon.png')
import math
for condition in ['clear','partly-cloudy','cloudy','rain','snow','fog','storm','unknown']:
    def symbol(d):
        def sun(cx,cy,r):
            E(d,(cx-r,cy-r,cx+r,cy+r),outline=C['yellow'],width=2)
            for i in range(8):
                a=i*math.tau/8;L(d,(cx+(r+3)*math.cos(a),cy+(r+3)*math.sin(a),cx+(r+7)*math.cos(a),cy+(r+7)*math.sin(a)),C['yellow'],2)
        def cloud():
            pts=[(11,37)]
            def curve(c1,c2,end):
                start=pts[-1]
                for i in range(1,21):
                    t=i/20;u=1-t;pts.append(tuple(u**3*start[k]+3*u*u*t*c1[k]+3*u*t*t*c2[k]+t**3*end[k] for k in (0,1)))
            curve((1,36),(2,23),(14,23));curve((14,9),(35,8),(41,22));curve((57,18),(63,37),(51,37));pts.append((11,37));q=[(int(x*SS),int(y*SS)) for x,y in pts];d.polygon(q,fill=C['background']);d.line(q,fill=C['accent'],width=2*SS,joint='curve')
        if condition=='clear':sun(32,27,13)
        elif condition=='unknown':
            L(d,(22,27,42,27),C['divider'],2)
        elif condition=='partly-cloudy':sun(19,17,9);cloud()
        elif condition=='fog':
            for y in (17,26,35):L(d,(10+(y%3)*3,y,54-(y%4)*2,y),C['accent'],2)
        else:
            cloud()
            if condition=='rain':
                for x in (20,32,44):L(d,(x,42,x-3,49),C['accent'],2)
            if condition=='snow':
                for x in (20,32,44):E(d,(x-1.6,45-1.6,x+1.6,45+1.6),fill=C['accent'])
            if condition=='storm':L(d,(33,39,27,46,35,46,29,53),C['yellow'],2)
    # Center weather-condition ink too, rather than assuming the original tile is centered.
    a=drawasset(64,55,symbol);crop=a.crop(a.getbbox());centered=Image.new('RGBA',(64,55));centered.alpha_composite(crop,((64-crop.width)//2,(55-crop.height)//2));centered.resize((52,45),Image.Resampling.LANCZOS).save(A/f'weather/{condition}.png')
# Small app icon, not a font file or a rendered demo value.
drawasset(96,96,lambda d:[E(d,(3,3,93,93),fill=C['background'],outline=C['divider'],width=2),L(d,(16,56,30,56,39,34,48,68,58,43,67,56,80,56),C['accent'],3)]).save(A/'icon.png')

# Original open-hand outline, matching the yellow apparent-temperature line.
def hand(d):
    L(d,(7,23,7,18,3,13,3,11,5,10,9,13,9,4,10,2,12,2,13,4,13,11,13,3,15,2,17,3,17,11,17,5,19,4,21,5,21,13,21,8,23,7,25,9,25,16,24,20,21,24,7,24),C['yellow'],1.65)
drawasset(28,27,hand).save(A/'weather/feels-like.png')

# Reuse the approved icon set in every dashboard, with optically centered ink.
from icons import pictogram
(A/'icons').mkdir(exist_ok=True)
for old in (A/'icons').glob('*.png'): old.unlink()
for name,sizes in {'heart':[24,30,32,44,48],'wind':[24,26,32],'umbrella':[24,28,32],'sunrise':[22,24],'sunset':[22,24],'moon':[24,28,44],'bed':[26,28],'clock':[18,20],'lungs':[26,32],'thermometer':[24,32]}.items():
    for size in sizes:
        pictogram(name,size,raster_size=max(96,size*4) if size>=40 else 96).save(A/f'icons/{name}-{size}.png')
# The identical yellow hand used in the forecast, with a square centered variant for rows.
from PIL import Image
source=Image.open(A/'weather/feels-like.png').convert('RGBA');source=source.crop(source.getbbox())
for size in [24,26]:
    a=source.copy();a.thumbnail((size-2,size-2),Image.Resampling.LANCZOS);im=Image.new('RGBA',(size,size));im.alpha_composite(a,((size-a.width)//2,(size-a.height)//2));im.save(A/f'icons/hand-{size}.png')
