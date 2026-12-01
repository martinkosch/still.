// A host-side contract smoke test; not the Zepp simulator.
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');
const assert = require('node:assert/strict');
const root = path.resolve(__dirname, '..');
const names = ['essential','analog','health','everyday','home'];
const sources = [8913152,8913153,8913155,8913159,10092800,10092801,10092803,10092807];
const snapshotDir = path.join(root,'tests','snapshots');
fs.mkdirSync(snapshotDir,{recursive:true});
function execute(name, locale, missing=false, twelve=false) {
  const dir=path.join(root,'faces',name);
  const cfg=JSON.parse(fs.readFileSync(path.join(dir,'app.json')));
  assert.equal(cfg.app.appType,'watchface'); assert.equal(cfg.permissions.length,0);
  const target=Object.keys(cfg.targets)[0]; const conf=cfg.targets[target];
  assert.deepEqual(conf.platforms.map(p=>p.deviceSource),sources); assert.equal(conf.designWidth,466);
  const assets=path.join(dir,'assets',target);
  const live=[]; const all=[]; const activeSensors=[];
  const sensorValues={ HEART:{last:missing?0:64}, SLEEP:{getTotalTime:()=>missing?0:462}, BATTERY:{current:missing?null:84}, WEATHER:{getForecastWeather:()=>({forecastData:{count:missing?0:1,data:missing?[]:[{low:4,high:10}]}})} };
  const mockSensor={id:{HEART:'HEART',SLEEP:'SLEEP',BATTERY:'BATTERY',WEATHER:'WEATHER'},event:{LAST:'LAST',CHANGE:'CHANGE'},createSensor(id){
    assert(sensorValues[id],`unknown sensor ${id}`);
    const events=new Map();const s=Object.assign({},sensorValues[id],{events,addEventListener(e,cb){assert.equal(typeof cb,'function');events.set(e,cb);},removeEventListener(e,cb){assert.equal(events.get(e),cb);events.delete(e);}});activeSensors.push([id,s]);return s;
  }};
  const enumObj=(a)=>Object.fromEntries(a.map(x=>[x,x]));
  function asset(v){
    if(typeof v==='string' && v.endsWith('.png')) assert(fs.existsSync(path.join(assets,v)),`missing ${name}: ${v}`);
    else if(Array.isArray(v)) v.forEach(asset); else if(v&&typeof v==='object') Object.values(v).forEach(asset);
  }
  const hmUI={show_level:{ONLY_NORMAL:1,ONLY_AOD:2,ONAL_AOD:2},widget:enumObj(['IMG','IMG_TIME','IMG_WEEK','IMG_DATE','TEXT_IMG','TIME_POINTER','WIDGET_DELEGATE']),align:enumObj(['LEFT','CENTER_H']),data_type:enumObj(['STEP','HEART','SLEEP','BATTERY','WEATHER_CURRENT','WEATHER_HIGH','WEATHER_LOW']),prop:enumObj(['TEXT','VISIBLE','SRC']),createWidget(kind,p){
    assert(kind,`${name} unknown widget`); asset(p);
    const rec={kind,params:p,visible:true}; const obj={setProperty(prop,value){if(prop==='TEXT')rec.params.text=value;else if(prop==='VISIBLE')rec.visible=value;else if(prop==='SRC'){asset(value);rec.params.src=value;}else throw Error(prop);}};
    live.push(rec); all.push(rec); return obj;
  }};
  let wf;
  const sandbox={hmUI,hmSensor:mockSensor,hmSetting:{getLanguage:()=>locale==='de'?7:2,getTimeFormat:()=>twelve?0:1},WatchFace(obj){wf=obj;},console};
  vm.runInNewContext(fs.readFileSync(path.join(dir,'watchface','index.js'),'utf8'),sandbox,{filename:name+'/index.js'});
  assert(wf); wf.onInit(); wf.build();
  const snap=JSON.parse(JSON.stringify(live));
  assert(snap.some(w=>w.kind==='IMG_TIME'||w.kind==='TIME_POINTER'));
  assert(snap.some(w=>w.params.show_level===2));
  assert(snap.filter(w=>w.params.show_level===2).every(w=>!w.params.second_path&&!w.params.type));
  if(name==='health'){
    assert(!activeSensors.some(([id])=>id==='SLEEP'));
    assert.equal(snap.filter(w=>w.kind==='TEXT_IMG'&&String(w.params.type).startsWith('WEATHER_')).length,3);
    assert(snap.filter(w=>w.kind==='TEXT_IMG'&&String(w.params.type).startsWith('WEATHER_')).every(w=>w.visible===!missing));
  }
  if(missing && name==='health') assert(snap.filter(w=>w.kind==='IMG'&&w.params.src.endsWith('/empty.png')&&w.visible).length===4);
  if(missing && name==='home') assert(snap.filter(w=>w.kind==='IMG'&&w.params.src.endsWith('/empty.png')&&w.visible).length===2);
  if(missing && name==='everyday') assert(snap.filter(w=>w.kind==='IMG'&&w.params.src.endsWith('/empty.png')&&w.visible).length===5);
  if(!missing && ['essential','home'].includes(name)){
    const s=activeSensors.find(([id])=>id==='BATTERY')[1]; s.current=50; s.events.get('CHANGE')(); assert(live.some(w=>w.params.src==='bar/5.png'));
  }
  if(!missing && ['health','home'].includes(name)){
    const s=activeSensors.find(([id])=>id==='HEART')[1];s.last=71;s.events.get('LAST')();assert(live.some(w=>w.kind==='TEXT_IMG'&&w.params.text==='71'));
  }
  const delegate=live.find(w=>w.kind==='WIDGET_DELEGATE'); if(delegate){delegate.params.pause_call();delegate.params.resume_call();}
  wf.onDestroy(); activeSensors.forEach(([id,s])=>assert.equal(s.events.size,0,`listener leak ${id}`));
  fs.writeFileSync(path.join(snapshotDir,`${name}-${locale}${missing?'-missing':''}${twelve?'-12h':''}.json`),JSON.stringify(snap,null,2));
}
for(const name of names){for(const locale of ['en','de']){execute(name,locale);execute(name,locale,true);execute(name,locale,false,true);}}
console.log('PASS: 30 mock runtime cases; all referenced assets exist; Active 2 target IDs; listener cleanup; missing-value and update checks.');
