// Pure validation / reduction helpers. No sensor starts or network calls.
export const finite = (n,lo,hi) => typeof n === 'number' && Number.isFinite(n) && n >= lo && n <= hi ? n : null
export const integer = (n,lo,hi) => {const v=finite(n,lo,hi);return v===null?null:Math.round(v)}
export const pad = n => String(n).padStart(2,'0')
export const show = (n,suffix='') => n===null||n===undefined?'—':String(n)+suffix
export function sleepText(n){return n===null?'—':Math.floor(n/60)+'h '+pad(n%60)+'m'}
export function hrSeries(raw,minute){
  const end=integer(minute,0,1439)
  const input=Array.isArray(raw)&&end!==null?raw.slice(0,end+1):[]
  const samples=[];let min=Infinity,max=-Infinity,total=0
  input.forEach((v,i)=>{const n=integer(v,25,250);if(n===null)return;samples.push({minute:i,bpm:n});min=Math.min(min,n);max=Math.max(max,n);total+=n})
  return {samples,min:samples.length?min:null,max:samples.length?max:null,avg:samples.length?Math.round(total/samples.length):null,count:samples.length,end:end===null?0:end}
}
// Each run contains adjacent minute readings only. Downsample within runs; never bridge gaps.
export function plotRuns(series,width){
  const runs=[];let run=[];let last=-2
  for(const p of series.samples){if(p.minute!==last+1&&run.length){runs.push(run);run=[]}run.push(p);last=p.minute}
  if(run.length)runs.push(run)
  const span=Math.max(1,series.end)
  return runs.map(r=>{
    const out=[];let b=null
    const flush=()=>{if(b)out.push({x:b.x,bpm:b.sum/b.n})}
    for(const p of r){const x=Math.min(width-1,Math.floor(p.minute/span*(width-1)));if(!b||b.x!==x){flush();b={x,sum:0,n:0}}b.sum+=p.bpm;b.n++}
    flush();return out
  })
}
export function plotRange(series){
  if(!series.count)return [40,120]
  const low=Math.max(20,Math.min(40,Math.floor(series.min/20)*20))
  const high=Math.max(120,Math.ceil(series.max/20)*20)
  return [low,high]
}
const allowed=['clear','partly-cloudy','cloudy','rain','snow','fog','storm','unknown']
// v1 snapshot is stored in this mini-program's private /data directory by the future local companion transport.
// Independent timestamps. Weather expires after six hours; HRV after 36 hours. Reject future timestamps.
export function parseSnapshot(raw,now){
  const result={weather:null,hrv:null,sleep:null}
  if(typeof raw!=='string'||raw.length>16384||!Number.isFinite(now))return result
  let p;try{p=JSON.parse(raw)}catch(_){return result}
  if(!p||p.schema!==1)return result
  const ageOk=(t,age)=>typeof t==='number'&&Number.isFinite(t)&&t>0&&t<=now+120&&now-t<=age
  const w=p.weather
  if(w&&ageOk(w.observedAt,21600)){
    const low=integer(w.lowC,-80,70),high=integer(w.highC,-80,70)
    result.weather={observedAt:w.observedAt,temp:integer(w.tempC,-80,70),feelsLike:integer(w.feelsLikeC,-100,85),low:low!==null&&high!==null&&low<=high?low:null,high:low!==null&&high!==null&&low<=high?high:null,wind:integer(w.windKmh,0,300),rain:integer(w.rainPct,0,100),condition:allowed.includes(w.condition)?w.condition:'unknown'}
  }
  const h=p.hrv
  if(h&&ageOk(h.measuredAt,129600)&&h.kind==='nightly'){
    const ms=integer(h.ms,1,1000);if(ms!==null)result.hrv={ms,measuredAt:h.measuredAt}
  }
  const n=p.sleep
  if(n&&ageOk(n.endedAt,129600)){
    const avgHr=integer(n.avgHrBpm,25,250),hrv=integer(n.hrvMs,1,1000)
    if(avgHr!==null||hrv!==null)result.sleep={endedAt:n.endedAt,avgHr,hrv}
  }
  return result
}

// Zepp Sleep uses minute offsets from midnight and firmware-defined stage constants.
// A night may cross midnight; normalize relative to the reported session start.
// Never infer a stage from an unknown model, missing span, or conflicting overlap.
export const STAGES=['awake','rem','light','deep']
const modDay=n=>((n%1440)+1440)%1440
const minuteOffset=n=>typeof n==='number'&&Number.isInteger(n)&&n>=-1440&&n<=2880?n:null
export const minuteLabel=n=>n===null?'—':pad(Math.floor(modDay(n)/60))+':'+pad(modDay(n)%60)
export function sleepSession(info,raw,constants){
  const duration=info?integer(info.totalTime,1,1440):null
  const score=duration===null?null:integer(info.score,1,100)
  const start=duration===null?null:minuteOffset(info.startTime),end=duration===null?null:minuteOffset(info.endTime)
  const span=start===null||end===null?0:modDay(end-start)
  const result={duration,score,start:null,end:null,span:0,segments:[],totals:{awake:null,rem:null,light:null,deep:null},coverage:0}
  if(!span||duration===null||duration>span)return result
  result.start=start;result.end=end;result.span=span
  if(!Array.isArray(raw)||!constants||raw.length>1440)return result
  const models=[constants.WAKE_STAGE,constants.REM_STAGE,constants.LIGHT_STAGE,constants.DEEP_STAGE]
  if(models.some(x=>typeof x!=='number'||!Number.isFinite(x))||new Set(models).size!==4)return result
  const minutes=Array(span).fill(-1)
  for(const p of raw){
    if(!p)continue
    const a=minuteOffset(p.start),b=minuteOffset(p.stop),stage=models.indexOf(p.model)
    if(a===null||b===null||stage<0)continue
    const offset=modDay(a-start),length=modDay(b-a)
    if(!length||offset+length>span)continue
    for(let i=offset;i<offset+length;i++)minutes[i]=minutes[i]===-1||minutes[i]===stage?stage:-2
  }
  const totals=[0,0,0,0];let current=-1,from=0
  for(let i=0;i<=span;i++){
    const v=i<span?minutes[i]:-1
    if(v>=0){totals[v]++;result.coverage++}
    if(v!==current){if(current>=0)result.segments.push({from,to:i,stage:STAGES[current]});current=v;from=i}
  }
  // Totals are exact only when every minute in the reported window has a known stage.
  if(result.coverage===span)STAGES.forEach((stage,i)=>{result.totals[stage]=totals[i]})
  return result
}
// Match companion overnight summaries to the end of the last reported native session.
// Infer the last local occurrence of end minute, not a calendar date from an undocumented API.
export function sleepRecovery(session,clock,summary){
  if(!summary||session.end===null||clock.now===null||clock.minuteOfDay===null)return null
  const elapsed=modDay(clock.minuteOfDay-modDay(session.end))*60
  const estimatedEnd=clock.now-elapsed
  return Math.abs(summary.endedAt-estimatedEnd)<=15*60?summary:null
}

// Detail-only projections. Preserve missing minutes and use the actual observed window.
export function hrWindow(series,minutes){
  const end=series.end,start=minutes===null?0:Math.max(0,end-minutes+1)
  const samples=series.samples.filter(p=>p.minute>=start&&p.minute<=end).map(p=>({...p,minute:p.minute-start}))
  const values=samples.map(p=>p.bpm)
  return {samples,start,end:end-start,min:values.length?Math.min(...values):null,max:values.length?Math.max(...values):null,avg:values.length?Math.round(values.reduce((a,b)=>a+b,0)/values.length):null,count:values.length}
}
const DAY=86400
const utcDate=n=>new Date(n*1000).toISOString().slice(0,10)
function dateDay(s){
  if(typeof s!=='string'||!/^20\d\d-\d\d-\d\d$/.test(s))return null
  const t=Date.parse(s+'T00:00:00Z')/1000
  return Number.isFinite(t)&&utcDate(t)===s?t:null
}
const ageOK=(t,now,age)=>finite(t,1,now+120)!==null&&now-t<=age
const timeOK=(t,lo,hi)=>Number.isInteger(t)&&finite(t,lo,hi)!==null
// Ignore duplicate timestamps rather than selecting conflicting values arbitrarily.
function uniqueSorted(rows,key){
  const counts=new Map();for(const r of rows)counts.set(r[key],(counts.get(r[key])||0)+1)
  return rows.filter(r=>counts.get(r[key])===1).sort((a,b)=>a[key]-b[key])
}
// All history comes from the same local private file, but is validated only for detail pages.
// Independent timestamps: a new weather transfer must never refresh old health data.
export function parseDetailSnapshot(raw,now){
  const out={forecast:null,nights:null}
  if(typeof raw!=='string'||raw.length>16384||!Number.isFinite(now))return out
  let p;try{p=JSON.parse(raw)}catch(_){return out}
  if(!p||p.schema!==1)return out
  const f=p.forecast
  if(f&&ageOK(f.issuedAt,now,21600)){
    const rows=Array.isArray(f.hours)&&f.hours.length<=24?f.hours:[]
    const hours=uniqueSorted(rows.filter(r=>r&&timeOK(r.at,Math.max(now-3600,f.issuedAt-3600),now+12*3600)).map(r=>({at:r.at,temp:integer(r.tempC,-80,70),feels:integer(r.feelsLikeC,-100,85),rain:integer(r.rainPct,0,100),wind:integer(r.windKmh,0,300)})),'at').filter(r=>r.temp!==null||r.feels!==null||r.rain!==null||r.wind!==null)
    const date=dateDay(f.localDate),today=Date.parse(utcDate(now)+'T00:00:00Z')/1000
    const dateOK=date!==null&&Math.abs(date-today)<=DAY
    out.forecast={issuedAt:f.issuedAt,hours,localDate:dateOK?f.localDate:null,sunrise:dateOK?integer(f.sunriseMinute,0,1439):null,sunset:dateOK?integer(f.sunsetMinute,0,1439):null}
  }
  // Legacy pressureHistory is deliberately ignored.
  const n=p.nightHistory
  if(n&&ageOK(n.generatedAt,now,129600)&&Array.isArray(n.nights)&&n.nights.length<=14){
    const end=dateDay(n.throughDate),today=Date.parse(utcDate(now)+'T00:00:00Z')/1000
    if(end!==null&&end<=today+DAY&&end>=today-2*DAY){
      const first=end-6*DAY
      const rows=n.nights.filter(r=>r&&timeOK(r.endedAt,now-9*DAY,Math.min(now+120,n.generatedAt+120))).map(r=>({day:dateDay(r.date),endedAt:r.endedAt,duration:integer(r.durationMin,1,1440),hrv:integer(r.hrvMs,1,1000),avgHr:integer(r.avgHrBpm,25,250),resp:finite(r.respPerMin,1,80),skinDelta:finite(r.skinTempDeltaC,-20,20)})).filter(r=>r.day!==null&&r.day>=first&&r.day<=end&&r.endedAt>=r.day-DAY&&r.endedAt<r.day+2*DAY)
      const valid=uniqueSorted(rows,'day')
      const days=Array.from({length:7},(_,i)=>{const day=first+i*DAY;return {date:utcDate(day),...(valid.find(r=>r.day===day)||{duration:null,hrv:null,avgHr:null,resp:null,skinDelta:null,endedAt:null})}})
      out.nights={generatedAt:n.generatedAt,throughDate:n.throughDate,days}
    }
  }
  return out
}
export function mean(values,decimals=0){const v=values.filter(x=>typeof x==='number'&&Number.isFinite(x));return v.length?Number((v.reduce((a,b)=>a+b,0)/v.length).toFixed(decimals)):null}
export function ageLabel(seconds,now){if(!Number.isFinite(seconds)||!Number.isFinite(now)||seconds>now+120)return null;return Math.max(0,Math.floor((now-seconds)/60))}
// Relative axis anchored to actual timestamps, not the number of available points.
export function timedRuns(rows,start,end,key,maxGap){
  const runs=[];let run=[];let previous=null
  for(const r of rows){if(r.at<start||r.at>end)continue;const v=r[key];if(v===null||v===undefined||!Number.isFinite(v)){if(run.length)runs.push(run);run=[];previous=null;continue}if(previous!==null&&r.at-previous>maxGap&&run.length){runs.push(run);run=[]}run.push({fraction:(r.at-start)/Math.max(1,end-start),value:v});previous=r.at}
  if(run.length)runs.push(run);return runs
}
