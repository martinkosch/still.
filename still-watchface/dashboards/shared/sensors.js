import * as sensors from '@zos/sensor'
import {getLanguage,getTimeFormat,TIME_FORMAT_12} from '@zos/settings'
import {readFileSync} from '@zos/fs'
import {finite,integer,pad,hrSeries,parseSnapshot,sleepSession,sleepRecovery,parseDetailSnapshot} from './data.js'
// Optional hardware APIs are guarded. Import namespace avoids requiring an optional constructor.
function call(s,method,...args){try{return s&&typeof s[method]==='function'?s[method](...args):null}catch(_){return null}}
function make(name){try{return typeof sensors[name]==='function'?new sensors[name]():null}catch(_){return null}}
export function locale(){try{return getLanguage()===7?'de':'en'}catch(_){return 'en'}}
export function clock(){
  const t=make('Time');const hour=integer(call(t,'getHours'),0,23),minute=integer(call(t,'getMinutes'),0,59)
  const stamp=finite(call(t,'getTime'),0,99999999999999)
  let twelve=false;try{twelve=getTimeFormat()===TIME_FORMAT_12}catch(_){}
  return {hour,minute,minuteOfDay:hour===null||minute===null?null:hour*60+minute,now:stamp===null?null:Math.floor(stamp/1000),time:hour===null||minute===null?'--:--':pad(twelve?(hour%12||12):hour)+':'+pad(minute),ampm:twelve&&hour!==null?(hour<12?'AM':'PM'):''}
}
function snapshot(t,detail=false){let raw;try{raw=readFileSync({path:'snapshot-v1.json',options:{encoding:'utf8'}})}catch(_){}return detail?{...parseSnapshot(raw,t.now),...parseDetailSnapshot(raw,t.now)}:parseSnapshot(raw,t.now)}
export function readDashboard(kind,detail=false){
  const t=clock(),out={clock:t,locale:locale()}
  if(kind==='pulse'||kind==='vitals'){
    const hr=make('HeartRate');out.last=integer(call(hr,'getLast'),25,250);out.resting=integer(call(hr,'getResting'),25,250)
    if(kind==='pulse')out.series=hrSeries(call(hr,'getToday'),t.minuteOfDay)
  }
  if(kind==='outside'){
    const s=snapshot(t,detail);out.weather=s.weather;if(detail)out.forecast=s.forecast
    // Mini-program Weather API was deprecated in 2023; do not make a cloud fetch or assume watchface data is available here.
  }
  if(kind==='vitals'){
    const oxy=make('BloodOxygen');const readings=call(oxy,'getLastFewHour',24)
    const valid=Array.isArray(readings)&&t.now!==null?readings.filter(x=>x&&finite(x.spo2,1,100)!==null&&finite(x.time,1,t.now+120)!==null&&t.now-x.time<=86400):[]
    valid.sort((a,b)=>a.time-b.time);out.spo2=valid.length?integer(valid[valid.length-1].spo2,1,100):null;if(detail)out.spo2Time=valid.length?valid[valid.length-1].time:null
    const stress=call(make('Stress'),'getCurrent');out.stress=stress?integer(stress.value,1,100):null
    const sleep=call(make('Sleep'),'getInfo');out.sleep=sleep?integer(sleep.totalTime,1,1440):null
    const s=snapshot(t,detail);out.hrv=s.hrv?s.hrv.ms:null;out.hrvTime=s.hrv?s.hrv.measuredAt:null;if(detail)out.nights=s.nights
  }
  if(kind==='sleep'){
    const sl=make('Sleep');out.session=sleepSession(call(sl,'getInfo'),call(sl,'getStage'),call(sl,'getStageConstantObj'))
    const s=snapshot(t,detail);out.recovery=sleepRecovery(out.session,t,s.sleep);if(detail)out.nights=s.nights
  }
  return out
}
