import {createWidget,widget,align,prop,text_style,event,getTextLayout} from '@zos/ui'
import {push,launchApp,SYSTEM_APP_WEATHER} from '@zos/router'
import {show,sleepText,plotRange,plotRuns,pad,minuteLabel,STAGES,hrWindow,timedRuns,mean,ageLabel} from './data.js'
const C={bg:0x070c09,primary:0xdbe6d9,accent:0x91b69a,line:0x34473b,yellow:0xd8b855,muted:0x91b69a}
const de={ 'SCORE':'WERT','HEART RATE':'HERZFREQUENZ','OUTSIDE':'DRAUSSEN','VITALS':'VITALWERTE','LAST · BPM':'LETZTER · BPM','TODAY':'HEUTE','NOW':'JETZT','RESTING':'RUHEPULS','MAX':'MAX','MIN':'MIN','AVG':'MITTEL','NO HISTORY':'KEINE MESSWERTE','WIND':'WIND','RAIN':'REGEN','WIND · KM/H':'WIND · KM/H','RAIN RISK · %':'REGENRISIKO · %','WEATHER':'WETTER','FORECAST':'VORHERSAGE','NO FORECAST':'KEINE VORHERSAGE','LAST SpO₂':'LETZTES SpO₂','NIGHT HRV · MS':'NACHT-HRV · MS','STRESS':'STRESS','SLEEP':'SCHLAF','NO SNAPSHOT':'KEIN SNAPSHOT','OPEN WEATHER':'WETTER ÖFFNEN','MEASUREMENTS':'MESSWERTE','DETAILS':'DETAILS','RECORDED · BPM':'GEMESSEN · BPM','FORECAST · CACHED':'WETTER · CACHE','SYNC NEEDED':'SYNC ERFORDERLICH','LAST VALUES':'LETZTE WERTE','TODAY · PULSE':'HEUTE · PULS','LAST SLEEP':'LETZTER SCHLAF','Pulse':'Puls','Outside':'Draußen','Vitals':'Vitalwerte','DASHBOARDS':'DASHBOARDS','Sleep':'Schlaf','FEELS LIKE':'GEFÜHLT','LAST NIGHT':'LETZTE NACHT','AWAKE':'WACH','REM':'REM','LIGHT':'LEICHT','DEEP':'TIEF','NO STAGES':'KEINE PHASEN','SLEEP SCORE':'SCHLAFWERT','NIGHT PULSE':'NACHTPULS','STAGE ESTIMATES':'PHASEN (SCHÄTZUNG)'}
Object.assign(de,{'1H':'1 STD','6H':'6 STD','DAY':'TAG','SAMPLES':'MESSWERTE','LAST RECORDED':'LETZTER WERT','HOURLY':'STÜNDLICH','NIGHT TRENDS':'NACHTTRENDS','7 NIGHTS':'7 NÄCHTE','AIR / FEELS LIKE':'LUFT / GEFÜHLT','RAIN CHANCE · %':'REGENRISIKO · %','SUNRISE':'AUFGANG','SUNSET':'UNTERGANG','NO HISTORY':'KEINE MESSWERTE','NO TREND':'KEIN VERLAUF','DURATION · H':'DAUER · STD','NIGHT HRV · MS':'NACHT-HRV · MS','NIGHT RESP. · /MIN':'ATMUNG · /MIN','SKIN Δ · °C':'HAUT Δ · °C','LAST SYNC':'DATENSTAND','NIGHTS':'NÄCHTE','MIN AGO':'MIN ALT','LATEST NIGHT':'LETZTE NACHT','HISTORY':'VERLAUF','OBSERVED':'GEMESSEN','NO FORECAST':'KEINE VORHERSAGE'})
const label=(l,k)=>l==='de'?(de[k]||k):k
const txt=(x,y,w,h,size,color,text='')=>createWidget(widget.TEXT,{x,y,w,h,text_size:size,color,text,align_h:align.CENTER_H,align_v:align.CENTER_V,text_style:text_style.ELLIPSIS})
const line=(x,y,w,h=2)=>createWidget(widget.FILL_RECT,{x,y,w,h,color:C.line})
const set=(w,t)=>w.setProperty(prop.TEXT,String(t))
// Icons and their text share a measured horizontal run and the same visual center.
// Documented Zepp getTextLayout + prop.MORE; a conservative fallback protects older firmware.
const I=(name,size=24)=>({icon:name,w:size,h:size,src:`icons/${name}-${size}.png`})
const T=(size=19,color=C.accent)=>({size,color})
const weatherPart={w:52,h:45,src:'weather/unknown.png',dynamic:true}
function measured(text,size){
  try{const r=getTextLayout(text,{text_size:size,text_width:0,wrapped:0});if(Number.isFinite(r.width)&&r.width>0)return Math.ceil(r.width)+4}catch(_){}
  return Math.ceil([...text].reduce((n,c)=>n+(/[0-9]/.test(c)?.65:/[ .:·]/.test(c)?.35:.8)*size,0))+4
}
function iconRow(cx,cy,maxWidth,parts,gap=7){
  const widgets=parts.map(p=>p.src?createWidget(widget.IMG,{x:0,y:0,src:p.src}):txt(0,0,1,1,p.size,p.color))
  const update=(...values)=>{
    let n=0;const items=parts.map(p=>p.src?{...p,actualSrc:p.dynamic?values[n++]:p.src}:{...p,text:String(values[n++]??'—'),fontSize:p.size})
    const measureItems=()=>items.forEach(p=>{p.width=p.src?p.w:measured(p.text,p.fontSize)})
    const total=()=>items.reduce((sum,p)=>sum+p.width,0)+gap*(items.length-1)
    measureItems()
    while(total()>maxWidth&&items.some(p=>!p.src&&p.fontSize>13)){for(const p of items)if(!p.src&&p.fontSize>13)p.fontSize--;measureItems()}
    let x=Math.round(cx-total()/2)
    items.forEach((p,i)=>{const w=p.width;if(p.src)widgets[i].setProperty(prop.MORE,{x,y:Math.round(cy-p.h/2),src:p.actualSrc});else{const h=Math.max(22,p.fontSize+6);widgets[i].setProperty(prop.MORE,{x,y:Math.round(cy-h/2),w,h,text_size:p.fontSize,text:p.text})}x+=w+gap})
  }
  return {update,widgets}
}
function fixedIcon(cx,cy,name,size=28){return createWidget(widget.IMG,{x:Math.round(cx-size/2),y:Math.round(cy-size/2),src:`icons/${name}-${size}.png`})}
function onceRow(cx,cy,maxWidth,parts,values,gap=7){const r=iconRow(cx,cy,maxWidth,parts,gap);r.update(...values);return r}
// Canonical layout tokens, generated from shared/design.json by dashboard-assets.py.
import {STYLE as S} from './style.js'
function headerTitle(l,key){return txt(93,S.titleY,280,S.titleHeight,S.titleSize,C.accent,label(l,key))}
function support(cx=233,w=280){return txt(cx-w/2,S.supportCenterY-12,w,24,S.supportSize,C.accent)}
function header(kind){
  const title=headerTitle('en',{pulse:'HEART RATE',outside:'OUTSIDE',vitals:'VITALS',sleep:'LAST NIGHT'}[kind]);
  let primary,sub,all=[title];
  if(kind==='pulse'){primary=iconRow(233,S.primaryCenterY,300,[I('heart',S.primaryIcon),T(S.primarySize,C.primary),T(20,C.accent)],S.primaryGap);sub=support();all.push(...primary.widgets,sub)}
  if(kind==='outside'){primary=iconRow(233,S.primaryCenterY,300,[weatherPart,T(S.primarySize,C.primary)],S.primaryGap);sub=iconRow(233,S.supportCenterY,310,[T(S.supportSize),I('hand',24),T(S.supportSize,C.yellow)],10);all.push(...primary.widgets,...sub.widgets)}
  if(kind==='sleep'){primary=iconRow(233,S.primaryCenterY,300,[I('moon',S.primaryIcon),T(S.primarySize,C.primary)],S.primaryGap);sub=support();all.push(...primary.widgets,sub)}
  if(kind==='vitals'){primary=[146,320].map(cx=>txt(cx-74,S.primaryCenterY-29,148,58,S.primarySize,C.primary));sub=[146,320].map(cx=>support(cx,160));all.push(...primary,...sub)}
  const update=d=>{const l=d.locale;set(title,label(l,{pulse:'HEART RATE',outside:'OUTSIDE',vitals:'VITALS',sleep:'LAST NIGHT'}[kind]));
    if(kind==='pulse'){primary.update(show(d.last),'bpm');set(sub,label(l,'LAST RECORDED'))}
    if(kind==='outside'){const w=d.weather;primary.update('weather/'+(w?w.condition:'unknown')+'.png',show(w&&w.temp,'°C'));sub.update(w?`${show(w.low,'°')}–${show(w.high,'°')}`:'—',show(w&&w.feelsLike,'°'))}
    if(kind==='sleep'){primary.update(sleepText(d.session.duration));set(sub,`${label(l,'SCORE')} ${show(d.session.score)}`)}
    if(kind==='vitals'){set(primary[0],show(d.hrv));set(primary[1],show(d.spo2,'%'));set(sub[0],label(l,'NIGHT HRV · MS'));set(sub[1],label(l,'LAST SpO₂'))}
  };return {update,all}
}
function weatherMetrics(y){
  const wind=iconRow(146,y,155,[I('wind',32),T(38,C.primary)],8),rain=iconRow(320,y,155,[I('umbrella',32),T(38,C.primary)],8);
  const units=txt(76,y+29,140,24,18,C.accent,'km/h');
  return {all:[...wind.widgets,...rain.widgets,units],update:d=>{const w=d.weather;wind.update(show(w&&w.wind));rain.update(show(w&&w.rain,'%'))}}
}
function bg(){createWidget(widget.FILL_RECT,{x:0,y:0,w:466,h:466,color:C.bg})}
function click(w,fn){w.addEventListener(event.CLICK_UP,fn)}
function jump(kind){push({url:'page/'+kind})}
function metric(cx,y,width,size=44){return {v:txt(cx-width/2,y,width,58,size,C.primary),l:txt(cx-width/2,y+60,width,25,18,C.accent)}}
function mset(m,v,l){set(m.v,v);set(m.l,l)}
// Clock digits reuse the exact same generated glyph design as Home, scaled for dashboards.
function makeClock(){
  const w=S.clockCell,h=S.clockHeight,cw=Math.round(S.clockSize*.19),gap=1,total=w*4+cw+gap*2,x=Math.floor((466-total)/2),y=S.clockY
  const xs=[x,x+w+gap,x+2*w+gap+cw,x+3*w+2*gap+cw]
  const digits=xs.map(xx=>createWidget(widget.IMG,{x:xx,y,src:'clock/empty.png'}))
  createWidget(widget.IMG,{x:x+2*w+gap,y,src:'clock/colon.png'})
  const am=txt(185,S.clockY-22,96,19,15,C.accent)
  return t=>{const chars=t.time.replace(':','');digits.forEach((d,i)=>d.setProperty(prop.SRC,`clock/${/[0-9]/.test(chars[i]||'')?chars[i]:'empty'}.png`));set(am,t.ampm||'')}
}
function graph(x,y,w,h){
  const cv=createWidget(widget.CANVAS,{x,y,w,h});const axis=[0,1,2].map(i=>txt(x-40,y+i*(h-14)/2-7,37,20,15,C.muted));
  const start=txt(x,y+h+3,90,22,17,C.accent),end=txt(x+w-90,y+h+3,90,22,17,C.accent)
  const missing=txt(x,y+Math.round(h/2)-13,w,28,21,C.accent)
  return {cv,axis,start,end,missing,w,h}
}
function drawGraph(g,s,l,range=null){
  const {cv,w,h}=g;const [lo,hi]=range||plotRange(s);const left=0,right=w-1,top=6,bottom=h-8;
  cv.clear({x:0,y:0,w,h});cv.setPaint({color:C.line,line_width:1});
  const ys=[top,Math.round((top+bottom)/2),bottom];ys.forEach((yy,i)=>{for(let x=left;x<right;x+=10)cv.drawLine({x1:x,y1:yy,x2:Math.min(x+5,right),y2:yy});set(g.axis[i],Math.round(hi-i*(hi-lo)/2))})
  set(g.start,minuteLabel(s.start===undefined?0:s.start));set(g.end,label(l,'NOW'));set(g.missing,s.count?'':label(l,'NO HISTORY'))
  const valueY=bpm=>Math.round(bottom-(bpm-lo)/(hi-lo)*(bottom-top))
  cv.setPaint({color:C.accent,line_width:3})
  for(const run of plotRuns(s,w)){
    if(run.length===1){const p=run[0];cv.drawPixel({x:p.x,y:valueY(p.bpm),color:C.primary});continue}
    for(let i=1;i<run.length;i++){const a=run[i-1],b=run[i];cv.drawLine({x1:a.x,y1:valueY(a.bpm),x2:b.x,y2:valueY(b.bpm)})}
  }
}
function pulse(){
  const h=header('pulse'),clock=makeClock(),g=graph(91,294,284,82),footer=txt(96,405,274,27,19,C.accent)
  click(g.cv,()=>jump('pulse'));[...h.all,footer].forEach(w=>click(w,()=>jump('pulse')))
  return d=>{let l=d.locale;h.update(d);clock(d.clock);drawGraph(g,d.series,l);set(footer,`${label(l,'RESTING')} ${show(d.resting)}  ·  ${label(l,'MAX')} ${show(d.series.max)}`)}
}

function outside(){
  const h=header('outside'),clock=makeClock(),m=weatherMetrics(340),footer=iconRow(233,412,285,[I('clock',20),T(18)]);line(95,296,276)
  ;[...h.all,...m.all,...footer.widgets].forEach(w=>click(w,()=>jump('outside')))
  return d=>{const l=d.locale,w=d.weather;h.update(d);clock(d.clock);m.update(d);footer.update(w?age(w.observedAt,d):label(l,'SYNC NEEDED'))}
}

function vitals(){
  const h=header('vitals'),clock=makeClock(),rhr=metric(146,311,150,38),stress=metric(320,311,150,38),footer=iconRow(233,418,265,[I('bed',26),T(20)])
  line(95,296,276);[...h.all,rhr.v,stress.v,...footer.widgets].forEach(w=>click(w,()=>jump('vitals')))
  return d=>{let l=d.locale;h.update(d);clock(d.clock);mset(rhr,show(d.resting),label(l,'RESTING')+' · bpm');mset(stress,show(d.stress),label(l,'STRESS'));footer.update(sleepText(d.sleep))}
}

// Four rows for firmware-estimated stages. Draw only known contiguous intervals.
const stageColors=[0xd0d5c2,0xa0c0b3,0x719f8e,0x426e61]
function sleepGraph(x,y,w,h){
  const cv=createWidget(widget.CANVAS,{x,y,w,h})
  const labels=STAGES.map((stage,i)=>txt(x-57,y+i*h/4,54,h/4,13,C.muted))
  const start=txt(x-5,y+h+2,83,22,17,C.accent),end=txt(x+w-78,y+h+2,83,22,17,C.accent)
  const missing=txt(x,y+h/2-13,w,26,19,C.accent)
  return {cv,w,h,labels,start,end,missing}
}
function drawSleep(g,session,l){
  const {cv,w,h}=g,row=h/4
  cv.clear({x:0,y:0,w,h});cv.setPaint({color:C.line,line_width:1})
  STAGES.forEach((stage,i)=>{const yy=Math.round(row*(i+.5));set(g.labels[i],label(l,stage.toUpperCase()));for(let x=0;x<w-1;x+=10)cv.drawLine({x1:x,y1:yy,x2:Math.min(x+5,w-1),y2:yy})})
  set(g.start,minuteLabel(session.start));set(g.end,minuteLabel(session.end));set(g.missing,session.segments.length?'':label(l,'NO STAGES'))
  if(!session.span)return
  for(const seg of session.segments){
    const i=STAGES.indexOf(seg.stage),y=Math.round(row*(i+.5)),a=Math.min(w-1,Math.floor(seg.from/session.span*w)),b=Math.max(a,Math.min(w-1,Math.ceil(seg.to/session.span*w)-1))
    cv.setPaint({color:stageColors[i],line_width:Math.max(3,Math.floor(row*.58))})
    if(a===b)cv.drawPixel({x:a,y,color:stageColors[i]});else cv.drawLine({x1:a,y1:y,x2:b,y2:y})
  }
}
function sleep(){
  const h=header('sleep'),clock=makeClock(),g=sleepGraph(98,294,276,88),footer=txt(91,414,284,24,17,C.accent)
  ;[...h.all,g.cv,footer].forEach(w=>click(w,()=>jump('sleep')))
  return d=>{const l=d.locale,q=d.session;h.update(d);clock(d.clock);drawSleep(g,q,l);set(footer,`${label(l,'DEEP')} ${show(q.totals.deep,'m')} · REM ${show(q.totals.rem,'m')}`)}
}

export function makeWidget(kind){bg();return kind==='pulse'?pulse():kind==='outside'?outside():kind==='sleep'?sleep():vitals()}
// Detail pages are intentionally separate from the glance widgets. No extra sensors start here.
const age=(t,d)=>{const a=ageLabel(t,d.clock.now);return a===null?'—':`${a} ${label(d.locale,'MIN AGO')}`}
const signed=(n,suffix='')=>n===null||n===undefined?'—':(n>0?'+':'')+String(Math.round(n*10)/10)+suffix
const shortDate=s=>s?`${s.slice(8,10)}.${s.slice(5,7)}`:'—'
const heading=headerTitle
function action(x,y,w,h,l,k,fn){const b=txt(x,y,w,h,21,C.primary,label(l,k)+' ›');click(b,fn);return b}
function trendChart(x,y,w,h,axisX=x-51){
  const cv=createWidget(widget.CANVAS,{x,y,w,h});const axis=[0,1,2].map(i=>txt(axisX,y+i*(h-12)/2-5,47,18,14,C.muted));
  const left=txt(x-10,y+h+1,95,20,16,C.accent),middle=txt(x+w/2-45,y+h+1,90,20,16,C.accent),right=txt(x+w-85,y+h+1,95,20,16,C.accent),empty=txt(x,y+h/2-14,w,28,18,C.accent)
  return {cv,w,h,axis,left,middle,right,empty}
}
function dashedSegment(cv,x1,y1,x2,y2,phase){
  const length=Math.hypot(x2-x1,y2-y1),cycle=13,on=8
  if(!length)return phase
  for(let i=0;i*cycle<phase+length;i++){
    const from=Math.max(0,i*cycle-phase),to=Math.min(length,i*cycle+on-phase)
    if(to<=from)continue
    const a=from/length,b=to/length
    cv.drawLine({x1:Math.round(x1+(x2-x1)*a),y1:Math.round(y1+(y2-y1)*a),x2:Math.round(x1+(x2-x1)*b),y2:Math.round(y1+(y2-y1)*b)})
  }
  return (phase+length)%cycle
}
function drawTrend(g,lines,range,labels,l,{bars=false,missing='NO TREND',decimals=0}={}){
  const {cv,w,h}=g;const [lo,hi]=range,top=5,bottom=h-7;
  cv.clear({x:0,y:0,w,h});cv.setPaint({color:C.line,line_width:1});
  ;[top,Math.round((top+bottom)/2),bottom].forEach((y,i)=>{for(let x=0;x<w-1;x+=10)cv.drawLine({x1:x,y1:y,x2:Math.min(x+5,w-1),y2:y});set(g.axis[i],Number((hi-i*(hi-lo)/2).toFixed(decimals)))})
  ;[g.left,g.middle,g.right].forEach((v,i)=>set(v,labels[i]||''));
  const x=p=>Math.max(0,Math.min(w-1,Math.round(p.fraction*(w-1))))
  const y=p=>Math.max(top,Math.min(bottom,Math.round(bottom-(p.value-lo)/(hi-lo)*(bottom-top))))
  let count=0
  for(const item of lines){cv.setPaint({color:item.color,line_width:bars?12:3});for(const run of item.runs){count+=run.length;if(bars){for(const p of run){cv.drawLine({x1:x(p),y1:y(p),x2:x(p),y2:bottom})}}else{if(run.length===1){const p=run[0];cv.drawPixel({x:x(p),y:y(p),color:item.color})}let phase=0;for(let i=1;i<run.length;i++){const a=run[i-1],b=run[i];if(item.dashed)phase=dashedSegment(cv,x(a),y(a),x(b),y(b),phase);else cv.drawLine({x1:x(a),y1:y(a),x2:x(b),y2:y(b)})}}}}
  set(g.empty,count?'':label(l,missing))
}
function autoRange(values,step,defaultRange){const v=values.filter(x=>typeof x==='number'&&Number.isFinite(x));if(!v.length)return defaultRange;const lo=Math.floor(Math.min(...v)/step)*step,hi=Math.ceil(Math.max(...v)/step)*step;return lo===hi?[lo-step,hi+step]:[lo,hi]}
function nightLines(nights,key,transform=x=>x){
  if(!nights)return [];const runs=[];let run=[];nights.days.forEach((d,i)=>{if(d[key]===null||d[key]===undefined){if(run.length)runs.push(run);run=[];return}run.push({fraction:(i+.5)/7,value:transform(d[key])})});if(run.length)runs.push(run);return runs
}
function nightLabels(n){return n?[shortDate(n.days[0].date),'',shortDate(n.throughDate)]:['—','','—']}
function pulseDetail(d){
  const l=d.locale;header('pulse').update(d);
  const g=graph(91,211,284,102),min=metric(126,337,105,34),avg=metric(233,337,105,34),max=metric(340,337,105,34),footer=txt(105,422,256,22,17,C.accent)
  const options=[['1H',60],['6H',360],['DAY',null]],buttons=options.map(([k],i)=>txt(83+i*100,174,100,29,21,C.primary,label(l,k)))
  const update=index=>{const s=hrWindow(d.series,options[index][1]);buttons.forEach((b,i)=>set(b,i===index?'['+label(l,options[i][0])+']':label(l,options[i][0])));drawGraph(g,s,l,index===2?null:autoRange(s.samples.map(p=>p.bpm),10,[40,120]));mset(min,show(s.min),label(l,'MIN'));mset(avg,show(s.avg),label(l,'AVG'));mset(max,show(s.max),label(l,'MAX'));set(footer,`${s.count} ${label(l,'SAMPLES')}`)}
  buttons.forEach((b,i)=>click(b,()=>update(i)));update(2)
}
function outsideDetail(d){
  const l=d.locale,w=d.weather,f=d.forecast;header('outside').update(d);weatherMetrics(213).update(d)
  onceRow(233,285,330,[I('sunrise',24),T(20),I('sunset',24),T(20)],[minuteLabel(f?f.sunrise:null),minuteLabel(f?f.sunset:null)],10)
  onceRow(233,311,290,[I('clock',20),T(17)],[w?age(w.observedAt,d):label(l,'SYNC NEEDED')])
  action(75,328,316,35,l,'HOURLY',()=>jump('outside-forecast'));line(92,365,282)
  action(80,373,306,35,l,'OPEN WEATHER',()=>{try{launchApp({appId:SYSTEM_APP_WEATHER,native:true})}catch(_){}})
}

function forecastDetail(d){
  const l=d.locale,f=d.forecast,rows=f?f.hours:[],start=d.clock.now||0,end=start+12*3600;set(heading(l,'HOURLY'),label(l,'HOURLY')+' · °C')
  // A dedicated left gutter keeps the hand clear of the y-axis labels and both curves.
  // Use the first valid feels-like value, not the current weather or a fabricated sample.
  const x=116,y=96,w=272,h=112,g=trendChart(x,y,w,h,35),g2=trendChart(86,260,302,75),axes=['+0h','+6h','+12h'];
  const air=timedRuns(rows,start,end,'temp',4500),feels=timedRuns(rows,start,end,'feels',4500),range=autoRange(rows.flatMap(r=>[r.temp,r.feels]),5,[-5,15]);
  drawTrend(g,[{color:C.primary,runs:air},{color:C.yellow,dashed:true,runs:feels}],range,axes,l,{missing:'NO FORECAST'})
  if(feels.length){const top=5,bottom=h-7,[lo,hi]=range,first=feels[0][0];const yy=Math.max(top,Math.min(bottom,Math.round(bottom-(first.value-lo)/(hi-lo)*(bottom-top))));createWidget(widget.IMG,{x:x-30,y:y+yy-13,src:'weather/feels-like.png'})}
  onceRow(233,244,150,[I('umbrella',24),T(18)],['%']);drawTrend(g2,[{color:C.accent,runs:timedRuns(rows,start,end,'rain',4500)}],[0,100],axes,l,{missing:'NO FORECAST'});
  const winds=rows.filter(r=>r.at>=start&&r.at<=end&&Number.isFinite(r.wind)).map(r=>r.wind),peak=winds.length?Math.max(...winds):null
  onceRow(233,371,310,[I('wind',24),T(17,C.primary)],[`${show(d.weather&&d.weather.wind)} · 12H MAX ${show(peak)} km/h`])
  onceRow(233,398,278,[I('sunrise',22),T(17),I('sunset',22),T(17)],[minuteLabel(f?f.sunrise:null),minuteLabel(f?f.sunset:null)],9)
  onceRow(233,423,240,[I('clock',18),T(15)],[f&&f.localDate?shortDate(f.localDate)+' · '+age(f.issuedAt,d):'—'])
}
function vitalsDetail(d){
  const l=d.locale;header('vitals').update(d);const r=metric(146,226,148,38),s=metric(320,226,148,38);
  mset(r,show(d.resting),label(l,'RESTING')+' · bpm');mset(s,show(d.stress),label(l,'STRESS'));
  onceRow(146,175,150,[I('clock',18),T(16)],[age(d.hrvTime,d)]);onceRow(320,175,150,[I('clock',18),T(16)],[age(d.spo2Time,d)]);
  onceRow(233,343,260,[I('bed',28),T(23,C.primary)],[sleepText(d.sleep)]);line(100,370,266)
  action(85,377,296,42,l,'NIGHT TRENDS',()=>jump('vitals-trends'))
}
function vitalsTrends(d){
  const l=d.locale,n=d.nights,days=n?n.days:[],latest=days.length?days[6]:null;heading(l,'NIGHT TRENDS');
  txt(77,89,312,25,19,C.accent,label(l,'NIGHT HRV · MS'));const g=trendChart(86,122,302,119);drawTrend(g,[{color:C.accent,runs:nightLines(n,'hrv')}],autoRange(days.map(x=>x.hrv),10,[20,80]),nightLabels(n),l);
  txt(98,277,270,25,18,C.accent,label(l,'LATEST NIGHT')+' · '+(latest?shortDate(latest.date):'—'));
  onceRow(144,341,155,[I('lungs',32),T(38,C.primary)],[show(latest&&latest.resp)],8);onceRow(322,341,155,[I('thermometer',32),T(38,C.primary)],[signed(latest&&latest.skinDelta)],8);txt(68,369,152,24,18,C.accent,'/min');txt(246,369,152,24,17,C.accent,label(l,'SKIN Δ · °C'))
  txt(109,410,248,23,17,C.accent,`${label(l,'AVG')} HRV ${show(mean(days.map(x=>x.hrv)),' ms')}`)
}
function sleepDetail(d){
  const l=d.locale,q=d.session,r=d.recovery;header('sleep').update(d)
  const g=sleepGraph(100,176,276,88);drawSleep(g,q,l)
  txt(56,291,354,25,18,C.accent,`${label(l,'AWAKE')} ${show(q.totals.awake,'m')} · REM ${show(q.totals.rem,'m')}`)
  txt(56,318,354,25,18,C.accent,`${label(l,'LIGHT')} ${show(q.totals.light,'m')} · ${label(l,'DEEP')} ${show(q.totals.deep,'m')}`)
  onceRow(233,357,280,[I('heart',24),T(21,C.primary)],[show(r&&r.avgHr,' bpm')])
  txt(100,376,266,25,18,C.primary,`${label(l,'NIGHT HRV · MS')} ${show(r&&r.hrv)}`)
  action(107,404,252,31,l,'7 NIGHTS',()=>jump('sleep-week'))
}
function sleepWeek(d){
  const l=d.locale,n=d.nights,days=n?n.days:[],dur=days.map(x=>x.duration===null?null:x.duration/60);heading(l,'7 NIGHTS');
  onceRow(233,95,160,[I('bed',26),T(19)],['h']);const g=trendChart(86,118,302,96);const max=Math.max(10,...dur.filter(x=>x!==null));drawTrend(g,[{color:C.accent,runs:nightLines(n,'duration',x=>x/60)}],[0,Math.ceil(max/2)*2],nightLabels(n),l,{bars:true});
  txt(76,240,314,26,18,C.primary,`${label(l,'AVG')} ${sleepText(mean(days.map(x=>x.duration)))} · ${dur.filter(x=>x!==null).length}/7`);
  txt(77,275,312,24,18,C.accent,label(l,'NIGHT HRV · MS'));const g2=trendChart(86,306,302,79);drawTrend(g2,[{color:C.accent,runs:nightLines(n,'hrv')}],autoRange(days.map(x=>x.hrv),10,[20,80]),nightLabels(n),l);
  txt(100,414,266,22,17,C.accent,`${label(l,'AVG')} HRV ${show(mean(days.map(x=>x.hrv)),' ms')}`)
}
export function makeDetail(kind,d){bg();switch(kind){case 'pulse':pulseDetail(d);break;case 'outside':outsideDetail(d);break;case 'outside-forecast':forecastDetail(d);break;case 'vitals':vitalsDetail(d);break;case 'vitals-trends':vitalsTrends(d);break;case 'sleep':sleepDetail(d);break;case 'sleep-week':sleepWeek(d);break}}
export function makeMenu(l){bg();headerTitle(l,'DASHBOARDS');['pulse','outside','vitals','sleep'].forEach((k,i)=>{const title=k.charAt(0).toUpperCase()+k.slice(1);const b=txt(92,111+i*70,282,58,34,C.primary,label(l,title));click(b,()=>jump(k));if(i<3)line(120,173+i*70,226)})}
