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
# Weather glyphs are raster compatibility outputs of the same SVG masters
# used directly by the design viewer.
from icons import rasterize, pictogram
for condition in ['clear','partly-cloudy','cloudy','rain','snow','fog','storm','unknown']:
    rasterize('weather-'+condition,52*SS,45*SS).resize((52,45),Image.Resampling.LANCZOS).save(A/f'weather/{condition}.png')
# Small app icon, not a font file or a rendered demo value.
drawasset(96,96,lambda d:[E(d,(3,3,93,93),fill=C['background'],outline=C['divider'],width=2),L(d,(16,56,30,56,39,34,48,68,58,43,67,56,80,56),C['accent'],3)]).save(A/'icon.png')

# Original apparent-temperature hand, also an SVG master.
rasterize('hand',28*SS,27*SS).resize((28,27),Image.Resampling.LANCZOS).save(A/'weather/feels-like.png')

# Reuse the approved icon set in every dashboard, with optically centered ink.
(A/'icons').mkdir(exist_ok=True)
for old in (A/'icons').glob('*.png'): old.unlink()
for name,sizes in {'heart':[24,30,32,44,48],'wind':[24,26,32],'umbrella':[24,28,32],'sunrise':[22,24],'sunset':[22,24],'moon':[24,28,44],'bed':[26,28],'clock':[18,20],'lungs':[26,32],'thermometer':[24,32]}.items():
    for size in sizes:
        pictogram(name,size,raster_size=max(96,size*4) if size>=40 else 96).save(A/f'icons/{name}-{size}.png')
# The identical Tabler hand, on the same square grid for metric rows.
for size in [24,26]:
    pictogram('hand',size,color=C['yellow']).save(A/f'icons/hand-{size}.png')
