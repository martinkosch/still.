#!/usr/bin/env python3
"""Generate Zepp projects and exact-size graphical assets. Preview uses the same layout.
Requires Pillow and Inter Display Light/Regular/Medium (external, not bundled).
"""
import os, json, math, sys
from pathlib import Path
from PIL import Image, ImageDraw, ImageFont
from icons import pictogram
R=Path(__file__).resolve().parents[1]
D=json.loads((R/'shared/design.json').read_text()); C=D['colors']; S=D['resolution']; TARGET=D['target']; SS=3
FONTDIR=Path(os.environ.get('STILL_FONT_DIR','/usr/share/fonts/opentype/inter'))
def font(size, weight='Regular'):
    paths=[FONTDIR/f'InterDisplay-{weight}.otf',FONTDIR/f'Inter-{weight}.ttf',FONTDIR/f'InterDisplay-{weight}.ttf']
    for p in paths:
        if p.exists(): return ImageFont.truetype(str(p),size*SS)
    raise SystemExit('Inter fonts not found. Set STILL_FONT_DIR; generated PNGs are already included.')
def rgba(w,h): return Image.new('RGBA',(w,h),(0,0,0,0))
def res(im): return im.resize((im.width//SS,im.height//SS),Image.Resampling.LANCZOS)
def txt(w,h,t,size,color,weight='Regular',tracking=0):
    im=rgba(w*SS,h*SS); d=ImageDraw.Draw(im); f=font(size,weight)
    widths=[d.textlength(ch,font=f) for ch in t]; width=sum(widths)+(len(t)-1)*tracking*SS
    box=f.getbbox(t); y=(h*SS-(box[3]-box[1]))/2-box[1]; x=(w*SS-width)/2
    for ch,cw in zip(t,widths): d.text((round(x),round(y)),ch,font=f,fill=color); x+=cw+tracking*SS
    return res(im)
def drawasset(w,h,fn):
    im=rgba(w*SS,h*SS); d=ImageDraw.Draw(im); fn(d); return res(im)
def L(d,xy,fill,width=1): d.line(tuple(int(v*SS) for v in xy),fill=fill,width=max(1,int(width*SS)))
def E(d,xy,fill=None,outline=None,width=1): d.ellipse(tuple(int(v*SS) for v in xy),fill=fill,outline=outline,width=max(1,int(width*SS)))
def B(d,xy,fill=None,outline=None,width=1,r=0): d.rounded_rectangle(tuple(int(v*SS) for v in xy),radius=r*SS,fill=fill,outline=outline,width=max(1,int(width*SS)))
class Face:
    def __init__(self,name):
        self.name=name; self.base=R/'faces'/name; self.a=self.base/'assets'/TARGET; self.a.mkdir(parents=True,exist_ok=True); self.defs=[]
    def save(self,p,im):
        f=self.a/p; f.parent.mkdir(parents=True,exist_ok=True); im.save(f,optimize=True); return p
    def widget(self,k,p,**extra): self.defs.append(dict(kind=k,params=p,**extra))
    def img(self,p,x,y,mode='@N',**kwargs):
        self.widget('IMG',dict(src=p,x=x,y=y,show_level=mode,**kwargs))
    def static(self,p,im,x,y,mode='@N'): self.save(p,im); self.img(p,x,y,mode)
    def label(self,key,eng,de,cx,y,w,h,size=22,color=None,tracking=2,weight='Medium'):
        for la,t in [('en',eng),('de',de)]: self.save(f'labels/{la}/{key}.png',txt(w,h,t,size,color or C['accent'],weight,tracking))
        self.img(f'labels/$lang/{key}.png',cx-w//2,y)
    def digits(self,key,w,h,size,color,weight='Regular'):
        arr=[]
        # Fixed width cell, shared vertical alignment for all digits.
        f=font(size,weight); box=f.getbbox('0123456789'); baseline=(h*SS-(box[3]-box[1]))/2-box[1]
        for i in range(10):
            im=rgba(w*SS,h*SS); d=ImageDraw.Draw(im); sw=d.textlength(str(i),font=f); d.text(((w*SS-sw)/2,baseline),str(i),font=f,fill=color)
            arr.append(self.save(f'{key}/{i}.png',res(im)))
        return arr
    def colon(self,key,w,h,size,color):
        # Explicit dots keep alignment independent of system text renderer.
        r=max(2,size*.027); cx=w/2; cy=h/2
        return self.save(f'{key}/colon.png',drawasset(w,h,lambda d:[E(d,(cx-r,cy+dy-r,cx+r,cy+dy+r),fill=color) for dy in (-size*.16,size*.16)]))
    def time(self,y,size,w,h,mode='@N'):
        key='clock/aod' if mode=='@A' else 'clock/normal'; color=C['aodText'] if mode=='@A' else C['primary']; gap=1; cw=round(size*.19)
        arr=self.digits(key,w,h,size,color,'Light'); colon=self.colon(key,cw,h,size,color)
        total=4*w+2*gap+cw; left=(S-total)//2; mx=left+2*w+gap+cw
        p=dict(hour_zero=1,hour_startX=left,hour_startY=y,hour_array=arr,hour_space=gap,hour_align='@align.LEFT',minute_zero=1,minute_startX=mx,minute_startY=y,minute_array=arr,minute_space=gap,minute_align='@align.LEFT',minute_follow=0,show_level=mode)
        # AM/PM only if 12-hour setting; above time, separate from date.
        for part in ('am','pm'):
            path=self.save(f'{key}/{part}.png',txt(42,19,part.upper(),15,color,'Medium'))
            p.update({part+'_x':(S-42)//2,part+'_y':y-22,**{part+'_'+la+'_path':path for la in ['en','sc','tc']}})
        self.widget('IMG_TIME',p); self.img(colon,left+2*w+gap,y,mode)
    def date(self,y,full=False,day_only=False):
        w,h,size=19,32,28; arr=self.digits('date/digit',w,h,size,C['accent'],'Medium')
        if day_only:
            self.widget('IMG_DATE',dict(day_startX=214,day_startY=y,day_zero=1,day_align='@align.LEFT',day_space=0,day_follow=0,day_sc_array=arr,day_tc_array=arr,day_en_array=arr,show_level='@N')); return
        weeks={'en':['MON','TUE','WED','THU','FRI','SAT','SUN'],'de':['MO','DI','MI','DO','FR','SA','SO']}; months={'en':['JAN','FEB','MAR','APR','MAY','JUN','JUL','AUG','SEP','OCT','NOV','DEC'],'de':['JAN','FEB','MÄR','APR','MAI','JUN','JUL','AUG','SEP','OKT','NOV','DEZ']}
        ww=83; mw=81; total=ww+2*w+(mw if full else 0)+8*(2 if full else 1); x=(S-total)//2
        for la in weeks:
            for i,t in enumerate(weeks[la]): self.save(f'date/{la}/week{i}.png',txt(ww,h,t,24,C['accent'],'Medium',2))
            for i,t in enumerate(months[la]): self.save(f'date/{la}/month{i}.png',txt(mw,h,t,24,C['accent'],'Medium',2))
        wa=[f'date/$lang/week{i}.png' for i in range(7)]; ma=[f'date/$lang/month{i}.png' for i in range(12)]
        self.widget('IMG_WEEK',dict(x=x,y=y,week_en=wa,week_tc=wa,week_sc=wa,show_level='@N'))
        p=dict(day_startX=x+ww+8,day_startY=y,day_zero=1,day_align='@align.LEFT',day_space=0,day_follow=0,day_sc_array=arr,day_tc_array=arr,day_en_array=arr,show_level='@N')
        if full: p.update(month_startX=x+ww+8+2*w+8,month_startY=y,month_follow=0,month_align='@align.LEFT',month_is_character=True,month_en_array=ma,month_tc_array=ma,month_sc_array=ma)
        self.widget('IMG_DATE',p)
    def metric(self,key,typ,cx,y,w,h,size,cell,color=None,source=None,unit=None):
        color=color or C['primary']; arr=self.digits('metric/'+key,cell,h,size,color,'Regular'); minus=self.save(f'metric/{key}/minus.png',txt(max(8,cell//2),h,'−',size,color)); dot=self.colon(f'metric/{key}',max(6,cell//3),h,size,color)
        p=dict(x=cx-w//2,y=y,w=w,h=h,font_array=arr,h_space=0,align_h='@align.CENTER_H',negative_image=minus,dot_image=dot,show_level='@N')
        if unit:
            uw=max(12,math.ceil(font(size).getlength(unit)/SS)+3); u=self.save(f'metric/{key}/unit.png',txt(uw,h,unit,size,color)); p.update(unit_en=u,unit_sc=u,unit_tc=u,imperial_unit_en=u,imperial_unit_sc=u,imperial_unit_tc=u)
        if source and source!='WEATHER': p['text']=''
        else: p['type']='@data.'+typ
        extra={}
        if source:
            dash=self.save(f'metric/{key}/empty.png',txt(40,h,'—',size,color)); extra=dict(source=source,empty=dict(src=dash,x=cx-20,y=y,show_level='@N'),unit=bool(unit))
        self.widget('TEXT_IMG',p,**extra)
    def bg(self,normal=None,aod=None):
        for mode,fn,col in [('@N',normal,C['background']),('@A',aod,C['aod'])]:
            im=Image.new('RGBA',(S*SS,S*SS),col); d=ImageDraw.Draw(im)
            if fn: fn(d,im)
            self.static('background/'+('aod' if mode=='@A' else 'normal')+'.png',res(im),0,0,mode)
    def dial(self,d,im,aod=False):
        for i in range(60):
            if aod and i%5: continue
            a=i*math.tau/60; r1=190 if i%5==0 else 204; r2=214
            L(d,(233+math.sin(a)*r1,233-math.cos(a)*r1,233+math.sin(a)*r2,233-math.cos(a)*r2),C['aodText'] if aod else C['primary'] if i%5==0 else C['minorTick'],2 if aod else 4 if i%5==0 else 1.5)
        if not aod:
            for n in (12,3,6,9):
                a=n*math.tau/12; x=round(233+math.sin(a)*154); y=round(233-math.cos(a)*154)
                im.alpha_composite(txt(60,40,str(n),29,C['primary'],'Medium').resize((60*SS,40*SS)),((x-30)*SS,(y-20)*SS))
            B(d,(199,316,267,361),outline=C['divider'],width=2,r=3)
    def hands(self,mode):
        aod=mode=='@A'; p={'show_level':mode}
        for name,length,tail,width,color in [('hour',117,17,10 if not aod else 6,C['primary'] if not aod else C['aodText']),('minute',171,19,6 if not aod else 4,C['primary'] if not aod else C['aodText']),('second',183,27,3,C['yellow'])]:
            if aod and name=='second': continue
            iw=max(width+8,14); ih=length+tail+8; pivot=(iw//2,length+4)
            # Keep rounded cap inside the sprite: top padding at least half-width.
            im=rgba(iw*SS,ih*SS); d=ImageDraw.Draw(im); top=max(4,width/2+1); L(d,(pivot[0],top,pivot[0],pivot[1]+tail),color,width); E(d,(pivot[0]-width/2,top-width/2,pivot[0]+width/2,top+width/2),fill=color)
            path=self.save(f'hands/{"aod" if aod else "normal"}/{name}.png',res(im))
            p.update({name+'_centerX':233,name+'_centerY':233,name+'_posX':pivot[0],name+'_posY':pivot[1],name+'_path':path})
        self.widget('TIME_POINTER',p)
        rad=5 if aod else 8; self.static(f'hands/{"aod" if aod else "normal"}/cap.png',drawasset(2*rad+2,2*rad+2,lambda d:E(d,(1,1,2*rad+1,2*rad+1),fill=C['aodText'] if aod else C['yellow'])),232-rad,232-rad,mode)
    def bar(self):
        for n in range(11):
            def f(d):
                B(d,(0,1,96,5),fill=C['divider'],r=2)
                if n: B(d,(0,1,round(96*n/10),5),fill=C['accent'],r=2)
            self.save(f'bar/{n}.png',drawasset(97,7,f))
        self.widget('IMG',dict(src='bar/0.png',x=185,y=348,show_level='@N'),source='BAR')
    def finish(self):
        name=self.name; name2=name.capitalize(); appid=D['faces'][name]; version=D.get('faceVersions',{}).get(name,{'code':D['versionCode'],'name':D['version']})
        cfg={'configVersion':'v3','app':{'appId':appid,'appName':'still. '+name2,'appType':'watchface','version':version,'vender':'still.','description':'Minimal offline watchface for Amazfit Active 2 Round','icon':'icon.png','cover':['preview.png']},'permissions':[],'runtime':{'apiVersion':{'compatible':'1.0.0','minVersion':'1.0.0','target':'4.2.0'}},'targets':{TARGET:{'module':{'watchface':{'path':'watchface/index','main':1,'editable':0,'lockscreen':1}},'platforms':[{'name':f'Active 2 Round {n}','deviceSource':n} for n in D['deviceSources']],'designWidth':S}},'i18n':{'en-US':{'appName':'still. '+name2},'de-DE':{'appName':'still. '+name2}},'defaultLanguage':'en-US','debug':False}
        (self.base/'app.json').write_text(json.dumps(cfg,indent=2)+'\n'); (self.base/'app.js').write_text('App({ globalData: {}, onCreate() {}, onDestroy() {} });\n')
        (self.base/'watchface').mkdir(exist_ok=True); (self.base/'watchface/index.js').write_text('// Generated by scripts/generate.py.\nconst FACE = '+json.dumps(self.defs,indent=2)+';\n'+(R/'shared/runtime.js').read_text()); (self.base/'layout.json').write_text(json.dumps(self.defs,indent=2)+'\n')
        # Zeus project includes a package manifest; no third party npm dependencies.
        (self.base/'package.json').write_text(json.dumps({'name':'still-'+name,'version':version['name'],'private':True,'scripts':{'build':'zeus build','dev':'zeus dev'}},indent=2)+'\n')

def weather_icon(d):
    # Generic weather section pictogram (not a weather-condition indicator).
    E(d,(13,3,39,29),outline=C['accent'],width=3)
    # Closed cloud contour sampled from cubic curves; fill masks the sun behind it.
    pts=[(18,45)]
    def curve(c1,c2,end):
        start=pts[-1]
        for i in range(1,21):
            t=i/20; u=1-t; pts.append(tuple(u**3*start[k]+3*u*u*t*c1[k]+3*u*t*t*c2[k]+t**3*end[k] for k in (0,1)))
    curve((5,45),(4,29),(18,27)); curve((18,10),(43,9),(48,26)); curve((67,23),(73,45),(57,45)); pts.append((18,45))
    q=[(round(x*SS),round(y*SS)) for x,y in pts]; d.polygon(q,fill=C['background']); d.line(q,fill=C['accent'],width=3*SS,joint='curve')

def weather_tile(w,h):
    a=drawasset(74,54,weather_icon); a=a.crop(a.getbbox()); a.thumbnail((w-4,h-4),Image.Resampling.LANCZOS)
    out=rgba(w,h);out.alpha_composite(a,((w-a.width)//2,(h-a.height)//2));return out

def build():
    f=Face('essential'); f.bg(); f.date(127); f.time(174,118,69,124); f.bar(); f.time(174,118,69,124,'@A'); f.finish()
    f=Face('analog'); f.bg(lambda d,i:f.dial(d,i),lambda d,i:f.dial(d,i,True)); f.date(322,day_only=True); f.hands('@N'); f.hands('@A'); f.finish()
    f=Face('health'); f.bg(); f.date(91,full=True); f.time(140,99,58,108); f.metric('pulse','HEART',172,274,96,52,42,26,source='HEART'); f.defs[-1]['params']['align_h']='@align.LEFT'; f.defs[-1]['empty']['x']=124; f.metric('steps','STEP',351,274,142,52,42,25); f.defs[-1]['params']['align_h']='@align.LEFT'; f.static('icons/heart.png',pictogram('heart',40),76,280); f.static('icons/steps.png',pictogram('steps',40),232,280); f.static('divider.png',drawasset(280,2,lambda d:L(d,(0,1,279,1),C['divider'],1)),93,260); f.static('weather-symbol.png',weather_tile(46,34),84,371); f.metric('current','WEATHER_CURRENT',174,368,90,40,30,19,C['accent'],source='WEATHER',unit='°'); f.metric('low','WEATHER_LOW',252,374,70,29,25,15,C['accent'],source='WEATHER',unit='°'); f.metric('high','WEATHER_HIGH',337,374,70,29,25,15,C['accent'],source='WEATHER',unit='°'); f.static('weather-divider.png',txt(24,29,'–',25,C['accent']),282,374); f.time(140,99,58,108,'@A'); f.finish()
    f=Face('everyday'); f.bg();
    f.static('weather-symbol.png',weather_tile(52,45),174,83); f.metric('current','WEATHER_CURRENT',293,80,126,50,42,25,C['primary'],source='WEATHER',unit='°'); f.defs[-1]['params']['align_h']='@align.LEFT'; f.defs[-1]['empty']['x']=234; f.metric('low','WEATHER_LOW',145,139,96,29,25,15,C['accent'],source='WEATHER',unit='°'); f.metric('high','WEATHER_HIGH',321,139,96,29,25,15,C['accent'],source='WEATHER',unit='°'); f.static('weather-divider.png',txt(32,29,'–',25,C['accent']),217,139); f.time(198,107,63,112); f.date(318,full=True); f.static('icons/battery.png',pictogram('battery',27),100,370); f.metric('battery','BATTERY',179,365,94,36,30,18,C['accent'],source='BATTERY',unit='%'); f.defs[-1]['params']['align_h']='@align.LEFT'; f.defs[-1]['empty']['x']=132; f.static('icons/heart.png',pictogram('heart',27),278,370); f.metric('pulse','HEART',345,365,74,36,30,18,C['accent'],source='HEART'); f.defs[-1]['params']['align_h']='@align.LEFT'; f.defs[-1]['empty']['x']=308; f.time(198,107,63,112,'@A'); f.finish()
    f=Face('home'); f.bg(); f.date(43,full=True)
    f.static('weather-symbol.png',weather_tile(52,45),174,83)
    f.metric('current','WEATHER_CURRENT',293,80,126,50,42,25,C['primary'],source='WEATHER',unit='°'); f.defs[-1]['params']['align_h']='@align.LEFT'; f.defs[-1]['empty']['x']=234
    style=D['dashboardStyle']; f.time(style['clockY'],style['clockSize'],style['clockCell'],style['clockHeight'])
    f.static('horizontal.png',drawasset(280,2,lambda d:L(d,(0,1,279,1),C['divider'],1)),93,302)
    f.metric('pulse','HEART',172,326,96,52,42,26,source='HEART'); f.defs[-1]['params']['align_h']='@align.LEFT'; f.defs[-1]['empty']['x']=124
    f.metric('steps','STEP',351,326,142,52,42,25); f.defs[-1]['params']['align_h']='@align.LEFT'
    f.static('icons/heart.png',pictogram('heart',40),76,332)
    f.static('icons/steps.png',pictogram('steps',40),232,332)
    f.bar(); f.defs[-1]['params']['y']=411
    f.time(style['clockY'],style['clockSize'],style['clockCell'],style['clockHeight'],'@A'); f.finish()
if __name__=='__main__': build()
