#!/usr/bin/env python3
# SPDX-License-Identifier: AGPL-3.0-or-later
"""Generate original raster glyphs using drawn paths (no bundled font). Preview uses same PNGs."""
from pathlib import Path
from PIL import Image, ImageDraw
import json

ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / 'assets' / 'active2-round'
S = 4
SAGE = '#91B69A'
TEXT = '#DBE6D9'
MUTED = '#A1B5A5'
# Rounded geometric digit strokes in a normalized 100 x 150 coordinate system.
PATHS = [
    [[(23,8),(77,8),(91,24),(91,126),(77,142),(23,142),(9,126),(9,24),(23,8)]],
    [[(30,34),(50,8),(50,142)],[(27,142),(73,142)]],
    [[(9,24),(23,8),(77,8),(91,24),(91,62),(9,130),(9,142),(91,142)]],
    [[(9,8),(77,8),(91,24),(91,60),(77,75),(36,75)],[(77,75),(91,90),(91,126),(77,142),(9,142)]],
    [[(70,142),(70,8),(9,94),(91,94)]],
    [[(91,8),(9,8),(9,75),(77,75),(91,90),(91,126),(77,142),(23,142),(9,126)]],
    [[(91,8),(35,8),(9,40),(9,126),(23,142),(77,142),(91,126),(91,90),(77,75),(9,75)]],
    [[(9,8),(91,8),(35,142)]],
    [[(23,8),(77,8),(91,24),(91,60),(77,75),(23,75),(9,60),(9,24),(23,8)],[(23,75),(9,90),(9,126),(23,142),(77,142),(91,126),(91,90),(77,75)]],
    [[(9,142),(65,142),(91,110),(91,24),(77,8),(23,8),(9,24),(9,60),(23,75),(91,75)]]
]

def graphic(size, color, lines=(), dots=(), width=3):
    im=Image.new('RGBA',(size[0]*S,size[1]*S)); d=ImageDraw.Draw(im)
    r=width*S/2
    for path in lines:
        pts=[(round(x*S),round(y*S)) for x,y in path]
        d.line(pts, fill=color,width=max(1,round(width*S)),joint='curve')
        for x,y in pts: d.ellipse((x-r,y-r,x+r,y+r),fill=color)
    for x,y,rad in dots: d.ellipse(((x-rad)*S,(y-rad)*S,(x+rad)*S,(y+rad)*S),fill=color)
    return im.resize(size,Image.Resampling.LANCZOS)

def save(im,path):
    p=ASSETS/path;p.parent.mkdir(parents=True,exist_ok=True);im.save(p)

def glyphs(prefix,w,h,stroke,color):
    for n,paths in enumerate(PATHS):
        lines=[[(3+x*(w-6)/100,4+y*(h-8)/150) for x,y in path] for path in paths]
        save(graphic((w,h),color,lines,width=stroke),f'{prefix}/{n}.png')

for name,color,stroke in [('normal',TEXT,6),('aod','#FFFFFF',2.4)]:
    glyphs(name,71,107,stroke,color)
    save(graphic((17,107),color,dots=[(8,38,stroke/2),(8,69,stroke/2)]),f'{name}/colon.png')
    # Tiny vector AM/PM markers, optional in 12-hour mode; no extra refresh work.
    for mark in ['am','pm']:
        a=[[(2,15),(8,2),(14,15)],[(5,10),(11,10)]] if mark=='am' else [[(2,15),(2,2),(12,2),(14,4),(14,7),(12,9),(2,9)]]
        m=[[(18,15),(18,2),(25,10),(32,2),(32,15)]]
        save(graphic((36,18),color,a+m,width=1.5),f'{name}/{mark}.png')
glyphs('small',25,31,2.1,SAGE)
save(graphic((10,31),SAGE,[[(2,15),(8,15)]],width=2),'small/dash.png')
glyphs('metric',22,38,2.6,TEXT)
save(graphic((19,38),TEXT,[[(3,29),(16,9)]],[(5,11,2.1),(14,27,2.1)],1.9),'metric/percent.png')
# still. wordmark, original outlined letter shapes.
save(graphic((100,34),SAGE,[[(20,10),(7,10),(4,14),(7,18),(17,18),(21,22),(17,26),(4,26)],[(31,4),(31,23),(34,26),(41,26)],[(26,10),(41,10)],[(50,10),(50,26)],[(62,4),(62,26)],[(74,4),(74,26)]],[(50,4,1.8),(87,26,2.2)],2.5),'normal/wordmark.png')
save(graphic((26,26),SAGE,[[(3,17),(8,11),(13,14),(17,5)],[(9,23),(14,18),(19,20),(23,11)]],width=2.2),'normal/steps.png')
save(graphic((26,26),SAGE,[[(2,6),(21,6),(21,20),(2,20),(2,6)],[(24,10),(24,16)],[(6,10),(6,16)],[(10,10),(10,16)],[(14,10),(14,16)]],width=1.9),'normal/battery.png')

def place(im,path,x,y): im.alpha_composite(Image.open(ASSETS/path).convert('RGBA'),(x,y))
def number(im,prefix,text,x,y,space=2):
    for c in text:
        path=f'{prefix}/{c}.png'; place(im,path,x,y); x+=Image.open(ASSETS/path).width+space

def preview(aod,hour='10',minute='09'):
    im=Image.new('RGBA',(466,466),'#000000'); prefix='aod' if aod else 'normal'
    number(im,prefix,hour,75,167,3);place(im,f'{prefix}/colon.png',223,167);number(im,prefix,minute,240,167,3)
    if not aod:
        place(im,'normal/wordmark.png',183,62);number(im,'small','11',176,107);place(im,'small/dash.png',230,107);number(im,'small','30',242,107)
        place(im,'normal/steps.png',151,298);place(im,'normal/battery.png',290,298)
        number(im,'metric','6842',118,329,1);number(im,'metric','82',271,329,1);place(im,'metric/percent.png',317,329)
    return im
normal=preview(False); aod=preview(True)
normal.save(ASSETS/'preview.png');normal.resize((314,314),Image.Resampling.LANCZOS).save(ASSETS/'icon.png')
(ROOT/'previews').mkdir(exist_ok=True)
normal.save(ROOT/'previews'/'normal.png');aod.save(ROOT/'previews'/'aod.png')
# Worst-case illuminated pixel count over all valid minutes; transparent glyph edges count too.
# Count per-digit maxima (a conservative bound), plus colon and both AM/PM markers.
maxdigit=max(sum(a>0 for a in Image.open(ASSETS/f'aod/{i}.png').getchannel('A').tobytes()) for i in range(10))
extra=sum(sum(a>0 for a in Image.open(ASSETS/f'aod/{k}.png').getchannel('A').tobytes()) for k in ['colon','am','pm'])
maxlit=(4*maxdigit+extra)/(3.141592653589793*233**2)
assert maxlit<.10, maxlit
# Validate each preview fits within the physical circle (allowing a 2 px edge margin).
for im in [normal,aod]:
    for y in range(466):
        for x in range(466):
            if any(im.getpixel((x,y))[:3]): assert (x-232.5)**2+(y-232.5)**2 <= 231**2, (x,y)
print(f'PASS: assets and previews generated; conservative AOD lit-pixel bound {maxlit:.2%} of round display')
(ROOT/'previews'/'checks.json').write_text(json.dumps({'aod_conservative_fraction_of_circle':maxlit,'preview_only':True},indent=2)+'\n')
