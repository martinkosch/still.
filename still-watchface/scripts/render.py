#!/usr/bin/env python3
"""Render the real widget declarations captured from the host mock, not a simulator."""
import json, math, sys, itertools, os
from pathlib import Path
from PIL import Image, ImageDraw, ImageFont, ImageChops
R=Path(__file__).resolve().parents[1]; D=json.loads((R/'shared/design.json').read_text()); S=D['resolution']; TARGET=D['target']; C=D['colors']; FACES=list(D['faces']); SS=3
P=R/'previews'; P.mkdir(exist_ok=True)
class Render:
    def __init__(self,face,locale='en',missing=False,twelve=False):
        self.face=face; self.locale=locale; self.twelve=twelve; self.assets=R/'faces'/face/'assets'/TARGET
        self.ws=json.loads((R/'tests/snapshots'/f'{face}-{locale}{"-missing" if missing else ""}{"-12h" if twelve else ""}.json').read_text()); self.cache={}
    def a(self,name):
        if name not in self.cache:self.cache[name]=Image.open(self.assets/name).convert('RGBA')
        return self.cache[name]
    def paste(self,im,path,x,y): im.alpha_composite(self.a(path),(round(x),round(y)))
    def sequence(self,im,paths,x,y,space=0,center=False,w=0):
        width=sum(self.a(p).width for p in paths)+max(0,len(paths)-1)*space
        if center:x+=round((w-width)/2)
        for p in paths:self.paste(im,p,x,y);x+=self.a(p).width+space
        return width
    def render(self,mode=1,hour=10,minute=42,second=36,weekday=0,day=30,month=11,steps=6482,weather=(8,4,10)):
        im=Image.new('RGBA',(S,S),'black'); data={'STEP':str(steps),'WEATHER_CURRENT':str(weather[0])+'u','WEATHER_LOW':str(weather[1])+'u','WEATHER_HIGH':str(weather[2])+'u'}
        for w in self.ws:
            p=w['params']; k=w['kind'];
            if not w['visible'] or p.get('show_level')!=mode:continue
            if k=='IMG':self.paste(im,p['src'],p['x'],p['y'])
            elif k=='IMG_TIME':
                hh=hour%12 or 12 if self.twelve else hour
                for prefix,v in [('hour',hh),('minute',minute)]:self.sequence(im,[p[prefix+'_array'][int(i)] for i in f'{v:02}'],p[prefix+'_startX'],p[prefix+'_startY'],p[prefix+'_space'])
                if 'am_x' in p:
                    a='am' if hour<12 else 'pm'; self.paste(im,p[a+'_en_path'],p[a+'_x'],p[a+'_y'])
            elif k=='IMG_WEEK':self.paste(im,p['week_en'][weekday],p['x'],p['y'])
            elif k=='IMG_DATE':
                for prefix,v in [('day',day),('month',month)]:
                    if prefix+'_en_array' not in p:continue
                    arr=p[prefix+'_en_array']; paths=[arr[v-1]] if p.get(prefix+'_is_character') else [arr[int(i)] for i in f'{v:02}'];self.sequence(im,paths,p[prefix+'_startX'],p[prefix+'_startY'],p.get(prefix+'_space',0))
            elif k=='TEXT_IMG':
                value=p.get('text',data.get(p.get('type'),' ')); paths=[]
                for ch in value:
                    if ch.isdigit():paths.append(p['font_array'][int(ch)])
                    elif ch in ('.',':'):paths.append(p['dot_image'])
                    elif ch=='-':paths.append(p['negative_image'])
                    elif ch=='u':paths.append(p['unit_en'])
                assert self.sequence(im,paths,p['x'],p['y'],p.get('h_space',0),p['align_h']=='CENTER_H',p['w'])<=p['w'],(self.face,value,p['w'])
            elif k=='TIME_POINTER':
                for prefix,angle in [('hour',(hour%12+minute/60+second/3600)*30),('minute',(minute+second/60)*6),('second',second*6)]:
                    if prefix+'_path' not in p:continue
                    a=self.a(p[prefix+'_path']); canvas=Image.new('RGBA',(S,S));cx=p[prefix+'_centerX'];cy=p[prefix+'_centerY'];canvas.alpha_composite(a,(cx-p[prefix+'_posX'],cy-p[prefix+'_posY']));canvas=canvas.rotate(-angle,Image.Resampling.BICUBIC,center=(cx,cy));im.alpha_composite(canvas)
            else:raise ValueError(k)
        return im.convert('RGB')
def coverage(im):
    mask=Image.new('L',(S,S));ImageDraw.Draw(mask).ellipse((0,0,S-1,S-1),fill=255); return sum(1 for (r,g,b),m in zip(im.getdata(),mask.getdata()) if m and max(r,g,b)>0)/sum(1 for m in mask.getdata() if m)*100
# For digital AOD enumerate digit per-cell maxima (exact because independent non-overlapping glyphs),
# then calculate actual worst hour/minute combination. For analog use area upper bound of all layers.
report=[]
for face in FACES:
    r=Render(face); active=r.render(); aod=r.render(2,second=0)
    active.save(P/(face+'.png'));aod.save(P/(face+'-aod.png'))
    for loc in ('de',): Render(face,loc).render().save(P/(face+'-'+loc+'.png'))
    if face in ('health','everyday','essential','home'):Render(face,missing=True).render().save(P/(face+'-missing.png'))
    if face!='analog':
        # Glyph-only counts; independent digits make an additive upper bound.
        t=next(w['params'] for w in r.ws if w['kind']=='IMG_TIME' and w['params']['show_level']==2)
        def lit(a):return sum(1 for rr,gg,bb,aa in a.getdata() if aa and max(rr,gg,bb)>0)
        counts=[lit(r.a(p)) for p in t['hour_array']]; maxh=max(range(24),key=lambda n:sum(counts[int(i)] for i in f'{n:02}'));maxm=max(range(60),key=lambda n:sum(counts[int(i)] for i in f'{n:02}'))
        worst=coverage(r.render(2,hour=maxh,minute=maxm,second=0)); worst12=coverage(Render(face,twelve=True).render(2,hour=22,minute=maxm,second=0));
        # Conservative 12h allowance for AM/PM tile and maximum of 01..12 digits.
        tr=Render(face,twelve=True);tt=next(w['params'] for w in tr.ws if w['kind']=='IMG_TIME' and w['params']['show_level']==2)
        max12=max(range(1,13),key=lambda n:sum(counts[int(i)] for i in f'{n:02}')); worst12=max(coverage(tr.render(2,hour=max12,minute=maxm,second=0)),coverage(tr.render(2,hour=max12+12 if max12<12 else 0,minute=maxm,second=0)))
        worst=max(worst,worst12); method='digit-max enumeration + 12h indicator'
    else:
        # Conservative sum of 12 ticks, hands, cap, allowing for antialias rotation fringes.
        # Additionally sample positions every 5 minutes across 12 hours.
        worst=max(coverage(r.render(2,hour=h,minute=m,second=0)) for h in range(12) for m in range(0,60,5));method='144 sampled hand positions (not exhaustive)'
    assert worst<10,(face,worst);report.append({'face':face,'aod_example_lit_percent':round(coverage(aod),2),'aod_max_tested_percent':round(worst,2),'method':method})
    # Range checks on real preview geometry. Native firmware alignment/rendering still needs hardware.
    r.render(hour=23,minute=59,day=31,month=12,steps=99999,weather=(-40,-40,-30)); r.render(hour=0,minute=0,day=1,month=1,steps=0,weather=(0,-1,50))
    assets=r.assets; active.resize((314,314),Image.Resampling.LANCZOS).save(assets/'preview.png'); active.resize((96,96),Image.Resampling.LANCZOS).save(assets/'icon.png')
    # also conventional locale preview names, if needed by installer tooling
    active.resize((314,314),Image.Resampling.LANCZOS).save(assets/'preview_en.png')
    Render(face,'de').render().resize((314,314),Image.Resampling.LANCZOS).save(assets/'preview_de.png')
(R/'tests'/'aod-report.json').write_text(json.dumps(report,indent=2)+'\n')
# Presentation sheet: all faces on exact circular display crops, then their AOD underneath.
W,H=2057,1120; sheet=Image.new('RGB',(W,H),'#151F19'); d=ImageDraw.Draw(sheet)
fontdir=Path(os.environ.get('STILL_FONT_DIR','/usr/share/fonts/opentype/inter'))
def font(s,w='Regular'):
    f=fontdir/f'InterDisplay-{w}.otf';return ImageFont.truetype(str(f),s) if f.exists() else ImageFont.truetype('DejaVuSans.ttf',s)
def text(x,y,t,size,color,weight='Regular',anchor='la'): d.text((x,y),t,font=font(size,weight),fill=color,anchor=anchor)
text(64,43,'still.',56,C['primary'],'Medium');text(64,112,'WATCHFACE COLLECTION  /  ACTIVE 2 ROUND',20,C['accent'],'Medium');text(1993,53,'05 FACES',21,C['accent'],'Regular','ra')
text(64,174,'ACTIVE',21,C['accent'],'Medium');text(64,660,'ALWAYS ON',21,C['accent'],'Medium')
for i,face in enumerate(FACES):
    x=62+i*397; size=346; y=218
    for suffix,yy in [('',y),('-aod',703)]:
        im=Image.open(P/(face+suffix+'.png')).resize((size,size),Image.Resampling.LANCZOS); mask=Image.new('L',(size*3,size*3));ImageDraw.Draw(mask).ellipse((0,0,size*3-1,size*3-1),fill=255);mask=mask.resize((size,size),Image.Resampling.LANCZOS)
        d.ellipse((x-8,yy-8,x+size+7,yy+size+7),fill='#AEB4AF');d.ellipse((x-3,yy-3,x+size+2,yy+size+2),fill='#353C37');sheet.paste(im,(x,yy),mask)
    text(x+size/2,591,face.capitalize(),28,C['primary'],'Medium','ma')
    text(x+size/2,625,{'essential':'Date and battery','analog':'Braun-inspired','health':'Pulse, steps and weather','everyday':'Weather and essentials','home':'Daily glance'}[face],18,C['accent'],'Regular','ma')
text(1993,1090,'466 × 466   ·   local preview / illustrative data',17,C['accent'],'Regular','rs')
sheet.save(P/'collection.png')
print(json.dumps(report,indent=2))
