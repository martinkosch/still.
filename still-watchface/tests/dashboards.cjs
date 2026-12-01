// Actual source executed in a controlled mock of the documented Zepp APIs; no device claims.
const fs=require('node:fs'),path=require('node:path'),vm=require('node:vm'),assert=require('node:assert/strict')
const root=path.resolve(__dirname,'..'),app=path.join(root,'dashboards'),assets=path.join(app,'assets','466x466-active-2-round')
const snapDir=path.join(root,'tests','dashboard-snapshots');fs.mkdirSync(snapDir,{recursive:true})
const now=1796035320 // fixed fixture time, not the current weather or personal data
const fixture={schema:1,weather:{observedAt:now-1800,tempC:8,feelsLikeC:5,lowC:4,highC:10,windKmh:12,rainPct:20,condition:'partly-cloudy'},hrv:{measuredAt:now-14400,kind:'nightly',ms:56},sleep:{endedAt:now-210*60,avgHrBpm:54,hrvMs:56}}
fixture.forecast={issuedAt:now-1800,localDate:'2026-11-30',sunriseMinute:480,sunsetMinute:1000,hours:Array.from({length:12},(_,i)=>({at:now+1080+i*3600,tempC:[8,9,10,10,10,9,8,7,6,6,5,4][i],feelsLikeC:[5,6,7,7,7,6,5,4,3,3,2,1][i],rainPct:[10,20,20,30,50,70,80,50,30,10,10,5][i],windKmh:[12,14,16,18,24,20,19,17,14,12,10,8][i]})).filter((_,i)=>i!==5)}
fixture.nightHistory={generatedAt:now-60,throughDate:'2026-11-30',nights:Array.from({length:7},(_,i)=>({date:'2026-11-'+(24+i),endedAt:now-210*60-(6-i)*86400,durationMin:[420,448,395,465,410,438,462][i],hrvMs:[52,57,48,61,55,59,56][i],avgHrBpm:54,respPerMin:14.2,skinTempDeltaC:.2})).filter((_,i)=>i!==2)}
const series=Array.from({length:643},(_,i)=>i>=146&&i<182||i>=500&&i<510?0:Math.round(56+6*Math.sin(i/15)+3*Math.sin(i/3)+Math.max(0,59*(1-Math.abs(i-352)/95))+Math.max(0,28*(1-Math.abs(i-465)/35))))
series[352]=120;series[642]=64
const glyphWidths=JSON.parse(fs.readFileSync(path.join(root,'tests/text-widths.json')));
const measure=(text,size)=>[...text].reduce((n,c)=>n+(glyphWidths[c]??.75)*size,0);
let runs=0,logic=0,alignmentChecks=0,headerChecks=0;const headers=new Map()
async function execute(kind,locale,scenario='normal',mode='widget'){
  const wide=scenario==='wide',fallback=scenario==='fallback';const missing=['missing','unsupported'].includes(scenario),stale=scenario==='stale',twelve=scenario==='12h';let calls=0,barometerCalls=0,events=[],records=[],timers=new Map(),seq=0,widgetDef,pageDef
  const no=()=>null
  const clk={getHours:()=>twelve?22:10,getMinutes:()=>42,getTime:()=>now*1000}
  const get=(v)=>()=>{calls++;return missing?null:v}
  function H(){this.getLast=get(wide?188:64);this.getResting=get(52);this.getToday=get(series)}
  function B(){barometerCalls++;throw Error("Outside must not instantiate a barometer")}
  function O(){this.getLastFewHour=get([{spo2:99,time:now-90000},{spo2:98,time:now-60},{spo2:255,time:now-1}])}
  function St(){this.getCurrent=get({value:24,time:now-90})}
  const stageConstants={WAKE_STAGE:8,REM_STAGE:3,LIGHT_STAGE:1,DEEP_STAGE:5}
  const sleepInfo={totalTime:462,startTime:1392,endTime:432,score:82}
  const spans=[[30,1],[55,5],[42,1],[25,3],[18,8],[40,1],[35,5],[30,3],[50,1],[30,5],[45,3],[40,1],[40,3]]
  let off=1392;const sleepStages=spans.map(([length,model])=>{const start=off%1440;off+=length;return {start,stop:off%1440,model}})
  // 480 minutes across midnight, 18 awake; fixture includes no synthetic values in production assets.
  assert.equal(off-1392,480)
  function Sl(){this.getInfo=get(sleepInfo);this.getStage=get(sleepStages);this.getStageConstantObj=get(stageConstants)}
  function T(){Object.assign(this,clk)}
  let snapshot=missing?null:stale?{...fixture,weather:{...fixture.weather,observedAt:now-40000},hrv:{...fixture.hrv,measuredAt:now-200000},sleep:{...fixture.sleep,endedAt:now-200000},forecast:{...fixture.forecast,issuedAt:now-40000},nightHistory:{...fixture.nightHistory,generatedAt:now-200000}}:fixture
  if(wide)snapshot={...fixture,weather:{...fixture.weather,tempC:-40,feelsLikeC:-55,lowC:-45,highC:-10,windKmh:123,rainPct:100},forecast:{...fixture.forecast,hours:fixture.forecast.hours.map((r,i)=>({...r,tempC:-40+i,feelsLikeC:-55+i,windKmh:123+i,rainPct:100}))}}
  if(scenario==='legacy')snapshot={...fixture,forecast:{...fixture.forecast,hours:fixture.forecast.hours.map(({windKmh,...r})=>r)}}
  if(['no-feels','delayed-feels','single-feels','zero-feels'].includes(scenario))snapshot={...fixture,forecast:{...fixture.forecast,hours:fixture.forecast.hours.map((r,i)=>({...r,feelsLikeC:scenario==='no-feels'||scenario==='delayed-feels'&&i<3||scenario==='single-feels'&&i!==2?null:scenario==='zero-feels'?0:r.feelsLikeC}))}}
  const sensor=scenario==='unsupported'?{Time:T}:{HeartRate:H,Barometer:B,BloodOxygen:O,Stress:St,Sleep:Sl,Time:T}
  const ui={widget:Object.fromEntries(['TEXT','IMG','FILL_RECT','CANVAS'].map(x=>[x,x])),align:{CENTER_H:'center',CENTER_V:'center'},prop:{TEXT:'text',SRC:'src',MORE:'more'},text_style:{ELLIPSIS:'ellipsis'},event:{CLICK_UP:'CLICK_UP'},getTextLayout(text,o){if(fallback)throw Error('measurement unavailable');return {width:measure(text,o.text_size),height:o.text_size}},createWidget(k,p){
    assert(k);if(p.src)assert(fs.existsSync(path.join(assets,p.src)),p.src)
    const r={kind:k,params:{...p},draw:[]};records.push(r);let paint={color:0xffffff,line_width:1};const handlers={}
    return {setProperty(key,value){if(key==='more'){if(value.src)assert(fs.existsSync(path.join(assets,value.src)),value.src);Object.assign(r.params,value);r.rowMoved=true}else{if(key==='src')assert(fs.existsSync(path.join(assets,value)),value);r.params[key]=value}},addEventListener(e,cb){assert.equal(e,'CLICK_UP');handlers[e]=cb;events.push(cb)},clear(){r.draw=[]},setPaint(v){paint={...v}},drawLine(v){assert(k==='CANVAS');for(const [x,y] of [[v.x1,v.y1],[v.x2,v.y2]])assert(x>=0&&x<p.w&&y>=0&&y<p.h,JSON.stringify(v));r.draw.push({op:'line',...paint,...v})},drawPixel(v){assert(v.x>=0&&v.x<p.w&&v.y>=0&&v.y<p.h);r.draw.push({op:'pixel',...paint,...v})}}
  }}
  let navigation=[];const router={push:v=>navigation.push(v),launchApp:v=>navigation.push(v),SYSTEM_APP_WEATHER:123}
  const mods={'@zos/sensor':sensor,'@zos/ui':ui,'@zos/router':router,'@zos/settings':{getLanguage:()=>locale==='de'?7:2,getTimeFormat:()=>twelve?0:1,TIME_FORMAT_12:0},'@zos/fs':{readFileSync:()=>snapshot?JSON.stringify(snapshot):undefined}}
  const ctx=vm.createContext({console,Date,SecondaryWidget:v=>widgetDef=v,Page:v=>pageDef=v,setTimeout(fn,delay){assert(delay>0&&delay<=60120);timers.set(++seq,fn);return seq},clearTimeout:id=>timers.delete(id)})
  const cache=new Map()
  const load=(id)=>{if(cache.has(id))return cache.get(id);let m;if(id in mods){const obj=mods[id];m=new vm.SyntheticModule(Object.keys(obj),function(){Object.entries(obj).forEach(([k,v])=>this.setExport(k,v))},{context:ctx,identifier:id})}else{m=new vm.SourceTextModule(fs.readFileSync(id,'utf8'),{context:ctx,identifier:id})}cache.set(id,m);return m}
  const entry=load(path.join(app,mode==='widget'?'secondary-widget':'page',kind+'.js'));await entry.link((spec,m)=>load(spec.startsWith('.')?path.resolve(path.dirname(m.identifier),spec):spec));await entry.evaluate()
  const def=mode==='widget'?widgetDef:pageDef;assert(def);def.build()
  if(mode==='widget'){assert.equal(timers.size,0);def.onResume();assert.equal(timers.size,1);def.onResume();assert.equal(timers.size,1);const [id,cb]=timers.entries().next().value;timers.delete(id);cb();assert.equal(timers.size,1);def.onPause();assert.equal(timers.size,0);const n=calls;cb();assert.equal(calls,n);assert.equal(timers.size,0);def.onResume();assert.equal(timers.size,1);def.onDestroy();assert.equal(timers.size,0)}
  const texts=records.filter(r=>r.kind==='TEXT').map(r=>r.params.text)
  if(kind==='pulse'){
    const size=44,heart=records.filter(r=>r.kind==='IMG'&&r.params.src.startsWith('icons/heart-'));
    assert.equal(heart.length,1);const h=heart[0];assert.equal(h.params.src,`icons/heart-${size}.png`);assert(h.rowMoved);
    const reading=missing?'—':wide?'188':'64';
    const v=records.find(r=>r.kind==='TEXT'&&r.rowMoved&&r.params.text===reading);assert(v,reading);
    const u=records.find(r=>r.kind==='TEXT'&&r.rowMoved&&r.params.text==='bpm');assert(u);
    assert.equal(v.params.x-h.params.x-size,10);assert(Math.abs(h.params.y+size/2-v.params.y-v.params.h/2)<=1);
    assert(Math.abs((h.params.x+u.params.x+u.params.w)/2-233)<=1);
    assert.equal(v.params.text_size,42);assert.equal(u.params.text_size,20);
    if(mode==='widget'){events[2]();assert.equal(navigation[0].url,'page/pulse');events[3]();assert.equal(navigation[1].url,'page/pulse');navigation.length=0;}
  }
  if(mode==='widget'){const sizes={pulse:[42],outside:[42],vitals:[42,42],sleep:[42]}[kind];const vals=records.filter(r=>r.kind==='TEXT'&&Math.abs(r.params.y+r.params.h/2-105)<=1&&r.params.color===0xdbe6d9);assert.deepEqual(vals.map(r=>r.params.text_size),sizes);assert.equal(records.filter(r=>r.kind==='IMG'&&r.params.src.startsWith('clock/')).length,5)}
  if(kind==='outside'){assert(records.some(r=>r.kind==='IMG'&&r.params.src.startsWith('icons/hand-')));if(!missing&&!stale)assert(texts.includes(wide?'-55°':'5°'))}
  if(kind==='sleep'){assert(texts.includes(missing?'—':'7h 42m'));assert(texts.includes(missing?(locale==='de'?'KEINE PHASEN':'NO STAGES'):'23:12'));if(!missing)assert(texts.includes('07:12'));if(mode==='detail'&&!missing&&!stale)assert(texts.some(x=>x.includes('54 bpm')))}
  if(kind==='vitals')assert(texts.includes(missing||stale?'—':'56'))
  if(kind==='outside'&&stale)assert(!texts.some(x=>x.includes('5°')))
  if((kind==='outside'||kind==='vitals')&&stale){assert(!texts.includes('8°C'));assert(!texts.includes('56'))}
  if(mode==='widget'&&twelve)assert(texts.includes('PM'))
  if(mode==='widget'&&events.length){events[0]();assert.equal(navigation[0].url,'page/'+kind)}
  if(kind==='index'){assert(events.length===4);events[0]();assert.equal(navigation[0].url,'page/pulse')}
  if(mode==='detail')assert.equal(timers.size,0)
  assert.equal(barometerCalls,0);if(kind==='outside'){assert.equal(calls,0);assert(!texts.some(x=>/PRESSURE|ALTITUDE|DRUCK|HÖHE/.test(x)));assert(texts.includes(missing||stale?'—':wide?'123':'12'));assert(texts.includes(missing||stale?'—':wide?'100%':'20%'))}
  if(mode==='detail'&&kind==='outside'){assert.equal(events.length,2);events[0]();events[1]();assert.equal(navigation[0].url,'page/outside-forecast');assert(navigation[1].native)}
  if(mode==='detail'&&kind==='vitals'){events[0]();assert.equal(navigation[0].url,'page/vitals-trends')}
  if(mode==='detail'&&kind==='sleep'){events[0]();assert.equal(navigation[0].url,'page/sleep-week')}
  if(mode==='detail'&&kind==='outside-forecast'){
    assert(texts.includes(missing||stale?'—':(locale==='de'?'30.11 · 30 MIN ALT':'30.11 · 30 MIN AGO')));assert(texts.some(x=>x.includes(missing||stale?'—':'08:00')))
    assert(texts.includes(missing||stale?'— · 12H MAX — km/h':scenario==='legacy'?'12 · 12H MAX — km/h':wide?'123 · 12H MAX 133 km/h':'12 · 12H MAX 24 km/h'))
    const markers=records.filter(r=>r.kind==='IMG'&&r.params.src==='weather/feels-like.png'),plot=records.find(r=>r.kind==='CANVAS'&&r.params.y===96),solid=plot.draw.filter(v=>v.color===0xdbe6d9),dash=plot.draw.filter(v=>v.color===0xd8b855)
    assert(!texts.some(x=>/^(AIR|LUFT|FEELS LIKE|GEFÜHLT) · °C$/.test(x)));assert(texts.includes(locale==='de'?'STÜNDLICH · °C':'HOURLY · °C'))
    if(!missing&&!stale){assert(solid.length);assert(solid.every(v=>v.op!=='line'||Math.abs(v.x2-v.x1)<30));if(scenario==='no-feels'){assert(!dash.length&&!markers.length)}else{assert(dash.length);assert.equal(markers.length,1);const p=markers[0].params,first=dash[0];assert.equal(p.x+30,plot.params.x);assert.equal(p.y+13,plot.params.y+(first.op==='pixel'?first.y:first.y1));assert(p.y>=83&&p.y+27<plot.params.y+plot.params.h+15);assert(dash.every(v=>v.op!=='line'||Math.hypot(v.x2-v.x1,v.y2-v.y1)<=10));if(scenario==='single-feels')assert.equal(first.op,'pixel');if(scenario==='delayed-feels')assert(first.x1>60);const left=Math.round(4.3/12*(plot.params.w-1)),right=Math.round(6.3/12*(plot.params.w-1));assert(dash.every(v=>v.op!=='line'||!(v.x1>left&&v.x1<right||v.x2>left&&v.x2<right)))}}else assert(!solid.length&&!dash.length&&!markers.length)

  }
  if(mode==='detail'&&kind==='vitals-trends')assert(texts.includes(missing||stale?'—':'14.2'))
  if(mode==='detail'&&kind==='sleep-week')assert(texts.some(x=>x.includes(missing||stale?'0/7':'6/7')))
  if(['pulse','outside','vitals','sleep'].includes(kind)){
    const header=records.filter(r=>r.kind==='TEXT'&&r.params.y+r.params.h<=155||r.kind==='IMG'&&!r.params.src.startsWith('clock/')&&r.params.y<155).map(r=>({kind:r.kind,params:r.params}));
    const key=[kind,locale,scenario].join('/');if(mode==='widget')headers.set(key,header);else if(headers.has(key)){assert.deepEqual(header,headers.get(key),key);headerChecks++}
  }
  let prev=null;
  for(const r of records){if(!r.rowMoved){prev=null;continue}const p=r.params,sz=r.kind==='IMG'?p.src.startsWith('weather/')?[52,45]:[+p.src.match(/-(\d+)\.png$/)[1],+p.src.match(/-(\d+)\.png$/)[1]]:[p.w,p.h],cy=p.y+sz[1]/2;
    assert(p.x>=0&&p.x+sz[0]<=466&&p.y>=0&&p.y+sz[1]<=466,JSON.stringify(p));if(r.kind==='TEXT')assert(measure(p.text,p.text_size)<=p.w+1,JSON.stringify(p));
    if(prev&&Math.abs(prev.cy-cy)<=1&&p.x>=prev.x){assert(p.x-prev.right>=6,JSON.stringify({prev,p}));alignmentChecks++}prev={x:p.x,right:p.x+sz[0],cy};alignmentChecks++;
  }
  fs.writeFileSync(path.join(snapDir,`${kind}-${locale}-${scenario}-${mode}.json`),JSON.stringify(records,null,2));runs++
  if(kind==='pulse'&&mode==='detail'){
    const n=calls;const labels=()=>records.filter(r=>r.kind==='TEXT').map(r=>r.params.text)
    for(const [idx,suffix,start] of [[0,'1h','09:43'],[1,'6h','04:43'],[2,'day','00:00']]){events[idx]();assert(labels().includes(start));assert.equal(calls,n);assert.equal(timers.size,0);if(!missing){assert(labels().includes(String(idx===0?60:idx===1?350:597)+' '+(locale==='de'?'MESSWERTE':'SAMPLES')))}fs.writeFileSync(path.join(snapDir,`pulse-${locale}-${scenario}-${suffix}-detail.json`),JSON.stringify(records,null,2));runs++}
  }
  if(kind==='pulse' &&scenario==='normal'&&mode==='widget'&&locale==='en'){
    const m=cache.get(path.join(app,'shared/data.js')).namespace
    const s=m.hrSeries([60,0,80,81,null,90],5);assert.equal(s.count,4);assert.equal(s.min,60);assert.equal(s.max,90);assert.equal(m.plotRuns(s,300).length,3);logic+=4
    assert.equal(m.hrSeries([60,255,90],0).count,1);assert.equal(m.hrSeries([],1).avg,null);assert.equal(m.hrSeries([60],null).count,0);logic+=3
    assert.equal(m.parseSnapshot(JSON.stringify(fixture),now).hrv.ms,56);assert.equal(m.parseSnapshot('{',now).weather,null);assert.equal(m.parseSnapshot(JSON.stringify(fixture),now+300000).weather,null);assert.equal(m.parseSnapshot(JSON.stringify(fixture),now-300000).hrv,null);logic+=4
    const bad={...fixture,weather:{...fixture.weather,lowC:20,highC:5,rainPct:105,windKmh:-1,condition:'bad'}};const p=m.parseSnapshot(JSON.stringify(bad),now).weather;assert(p.low===null&&p.high===null&&p.rain===null&&p.wind===null&&p.condition==='unknown');logic++
    assert.equal(m.parseSnapshot(JSON.stringify(fixture),now).weather.feelsLike,5);const old={...fixture,weather:{...fixture.weather}};delete old.weather.feelsLikeC;assert.equal(m.parseSnapshot(JSON.stringify(old),now).weather.feelsLike,null);assert.equal(m.parseSnapshot(JSON.stringify({...fixture,weather:{...fixture.weather,feelsLikeC:200}}),now).weather.feelsLike,null);logic+=3
    const q=m.sleepSession(sleepInfo,sleepStages,stageConstants);assert.equal(q.span,480);assert.equal(q.coverage,480);assert.equal(q.totals.awake,18);assert.equal(q.totals.deep,120);assert.equal(q.totals.rem,140);assert.equal(q.segments.length,13);logic+=6
    const gap=m.sleepSession(sleepInfo,sleepStages.slice(1),stageConstants);assert.equal(gap.coverage,450);assert.equal(gap.totals.deep,null);assert.equal(gap.segments[0].from,30);logic+=3
    const overlap=m.sleepSession(sleepInfo,[...sleepStages,{start:1392,stop:1402,model:5}],stageConstants);assert.equal(overlap.coverage,470);assert.equal(overlap.segments[0].from,10);logic+=2
    assert.equal(m.sleepSession(sleepInfo,sleepStages,null).segments.length,0);assert.equal(m.sleepSession(null,null,null).duration,null);assert.equal(m.sleepSession({...sleepInfo,startTime:0,endTime:0},sleepStages,stageConstants).span,0);logic+=3
    const negative=m.sleepSession({...sleepInfo,startTime:-48},sleepStages.map(x=>({...x,start:x.start>=1392?x.start-1440:x.start,stop:x.stop>=1392?x.stop-1440:x.stop})),stageConstants);assert.equal(negative.coverage,480);logic++
    const summary=m.parseSnapshot(JSON.stringify(fixture),now).sleep;assert.equal(m.sleepRecovery(q,{now,minuteOfDay:642},summary).avgHr,54);assert.equal(m.sleepRecovery(q,{now,minuteOfDay:642},{...summary,endedAt:now-3600}),null);logic+=2
    const full=m.hrSeries(series,642),hour=m.hrWindow(full,60),six=m.hrWindow(full,360);assert.equal(hour.start,583);assert.equal(hour.count,60);assert.equal(six.count,350);assert.equal(m.hrWindow(full,null).count,597);assert.equal(m.hrWindow(m.hrSeries([60,0,80],2),60).start,0);logic+=5
    const ext=m.parseDetailSnapshot(JSON.stringify(fixture),now);assert.equal(ext.forecast.hours.length,11);assert.equal(ext.forecast.sunrise,480);assert(!Object.hasOwn(ext,'pressure'));assert.equal(ext.nights.days.length,7);assert.equal(ext.nights.days[2].duration,null);assert.equal(ext.nights.days[6].resp,14.2);logic+=6
    assert.equal(m.parseDetailSnapshot('{}',now).nights,null);assert.equal(m.parseDetailSnapshot(JSON.stringify(fixture),now+300000).forecast,null);assert.equal(m.parseDetailSnapshot(JSON.stringify(fixture),now+300000).nights,null);logic+=3
    const wrong={...fixture,pressureHistory:{source:'watch-barometer',generatedAt:now,samples:[{at:now,hpa:1018}]},nightHistory:{...fixture.nightHistory,throughDate:'2026-11-31'}};const nope=m.parseDetailSnapshot(JSON.stringify(wrong),now);assert(!Object.hasOwn(nope,'pressure'));assert.equal(nope.nights,null);assert.equal(nope.forecast.hours.length,11);logic+=3
    const windy={...fixture,forecast:{...fixture.forecast,hours:[{at:now+3600,windKmh:0},{at:now+7200,windKmh:301},{at:now+10800,windKmh:24},{at:now+14400,tempC:6,windKmh:-1}]}};const windRows=m.parseDetailSnapshot(JSON.stringify(windy),now).forecast.hours;assert.equal(windRows.length,3);assert.equal(windRows[0].wind,0);assert.equal(windRows[1].wind,24);assert.equal(windRows[2].wind,null);logic+=4
    const dup={...fixture,forecast:{...fixture.forecast,hours:[...fixture.forecast.hours,fixture.forecast.hours[0]]}};assert.equal(m.parseDetailSnapshot(JSON.stringify(dup),now).forecast.hours.length,10);logic++
    const runs=m.timedRuns([{at:0,v:1},{at:3600,v:2},{at:10800,v:3},{at:14400,v:null},{at:18000,v:4}],0,18000,'v',4500);assert.equal(runs.length,3);assert.equal(runs[0][1].fraction,.2);assert.equal(m.mean([1,null,3]),2);assert.equal(m.mean([null]),null);assert.equal(m.ageLabel(now-90,now),1);logic+=5
  }
}
;(async()=>{const cfg=JSON.parse(fs.readFileSync(path.join(app,'app.json')));assert.equal(cfg.app.appType,'app');assert(!cfg.permissions.some(x=>x.includes('network')||x.includes('barometer')));assert(!Object.values(cfg.targets)[0].module.page.pages.includes('page/outside-pressure'));assert.equal(Object.values(cfg.targets)[0].module['secondary-widget'].widgets.length,4);for(const l of ['en','de']){for(const kind of ['pulse','outside','vitals','sleep']){for(const s of ['normal','missing','stale','12h','unsupported'])await execute(kind,l,s);for(const s of ['normal','missing','stale'])await execute(kind,l,s,'detail')}for(const k of ['outside-forecast','vitals-trends','sleep-week'])for(const s of ['normal','missing','stale'])await execute(k,l,s,'detail');for(const s of ['legacy','no-feels','delayed-feels','single-feels','zero-feels'])await execute('outside-forecast',l,s,'detail');for(const k of ['pulse','outside','vitals','sleep'])for(const q of ['wide','fallback'])await execute(k,l,q);for(const q of ['wide','fallback'])for(const k of ['pulse','outside','vitals','sleep','outside-forecast'])await execute(k,l,q,'detail');await execute('index',l,'normal','detail')}console.log(`PASS: ${runs} dashboard widget/detail/menu scenarios, ${logic} data assertions, ${alignmentChecks} icon-row bounds/spacing checks, ${headerChecks} identical paired-header checks, focus timer cancellation, navigation, drawing bounds, local-cache expiry, missing-data behavior.`)})().catch(e=>{console.error(e);process.exit(1)})
