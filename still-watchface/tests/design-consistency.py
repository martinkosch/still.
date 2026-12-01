#!/usr/bin/env python3
"""Source-derived raster checks for the shared design system."""
from pathlib import Path
from PIL import Image
import json
R=Path(__file__).resolve().parents[1];A=R/'dashboards/assets/466x466-active-2-round';H=R/'faces/home/assets/466x466-active-2-round/clock/normal';P=R/'previews'
for name in [str(i) for i in range(10)]+['colon']:
    a=Image.open(A/'clock'/f'{name}.png').convert('RGBA');b=Image.open(H/f'{name}.png').convert('RGBA')
    assert a.size==b.size and a.tobytes()==b.tobytes(),name
count=0
for kind in ['pulse','outside','vitals','sleep']:
    for locale in ['en','de']:
        for scenario in ['normal','missing','stale','wide','fallback']:
            a=Image.open(P/f'dashboard-{kind}-{locale}-{scenario}.png');b=Image.open(P/f'detail-{kind}-{locale}-{scenario}.png')
            assert a.crop((0,0,466,155)).tobytes()==b.crop((0,0,466,155)).tobytes(),(kind,locale,scenario)
            count+=1
style=json.loads((R/'shared/design.json').read_text())['dashboardStyle']
for m in json.loads((R/'faces/home/layout.json').read_text()):
    if m['kind']=='IMG_TIME':assert m['params']['hour_startY']==style['clockY']
print(f'PASS: {count} pixel-identical paired headers, 11 pixel-identical Home/widget clock assets, aligned active/AOD Home clock.')
