// Application protocol only. A future adapter must authenticate and route the Zepp messages.
// No Bluetooth listeners, background timers, arbitrary file paths or sensor calls live here.
import {parseSnapshot,parseDetailSnapshot} from './data.js'

export const WIRE={HEADER:28,MAX_SNAPSHOT:16384,MAX_CHUNK:1024,LIFETIME_MS:120000,
  BEGIN:1,DATA:2,COMMIT:3,ABORT:4,ACK:5,ERROR:6,
  INVALID_FRAME:1,BUSY:2,EXPIRED:3,OUT_OF_ORDER:4,INTEGRITY:5,INVALID_SNAPSHOT:6,STORAGE:7,STALE:8,UNKNOWN_TRANSFER:9}
const MAX_SAFE=9007199254740991
const own=(o,k)=>Object.prototype.hasOwnProperty.call(o,k)
const utf8Size=s=>{let n=0;for(const c of s){const p=c.codePointAt(0);n+=p<128?1:p<2048?2:p<65536?3:4}return n}
const whole=(v,lo,hi)=>Number.isInteger(v)&&v>=lo&&v<=hi
const bytes=input=>input instanceof Uint8Array?input:input instanceof ArrayBuffer?new Uint8Array(input):null
export function crc32(input){
  let crc=0xffffffff
  for(const byte of input){crc^=byte;for(let i=0;i<8;i++)crc=(crc>>>1)^((crc&1)?0xedb88320:0)}
  return (crc^0xffffffff)>>>0
}
export function encodeFrame(f){
  const payload=f.payload===undefined?new Uint8Array(0):bytes(f.payload)
  if(!payload||!whole(f.type,1,6)||!whole(f.id,1,0xffffffff)||!whole(f.offset,0,WIRE.MAX_SNAPSHOT)||
    !whole(f.argument,0,0xffffffff)||!whole(f.revisionMs,1,MAX_SAFE)||payload.length>WIRE.MAX_CHUNK||
    (f.type===WIRE.DATA?payload.length===0:payload.length!==0))throw Error('Invalid dashboard frame')
  const result=new Uint8Array(WIRE.HEADER+payload.length),view=new DataView(result.buffer)
  result.set([0x53,0x54,0x4c,0x31,f.type,0]);view.setUint16(6,payload.length,true)
  view.setUint32(8,f.id,true);view.setUint32(12,f.offset,true);view.setUint32(16,f.argument,true)
  view.setUint32(20,f.revisionMs%0x100000000,true);view.setUint32(24,Math.floor(f.revisionMs/0x100000000),true)
  result.set(payload,WIRE.HEADER);return result
}
export function decodeFrame(input){
  const data=bytes(input)
  if(!data||data.length<WIRE.HEADER||data.length>WIRE.HEADER+WIRE.MAX_CHUNK)throw Error('Invalid dashboard frame length')
  const view=new DataView(data.buffer,data.byteOffset,data.byteLength)
  if(view.getUint32(0,true)!==0x314c5453||data[5]!==0||data.length!==WIRE.HEADER+view.getUint16(6,true))throw Error('Invalid dashboard frame header')
  const f={type:data[4],id:view.getUint32(8,true),offset:view.getUint32(12,true),argument:view.getUint32(16,true),
    revisionMs:view.getUint32(20,true)+view.getUint32(24,true)*0x100000000,payload:data.slice(WIRE.HEADER)}
  encodeFrame(f);return f
}

// Zepp does not guarantee a global TextDecoder; reject malformed UTF-8 rather than replacing bytes.
export function decodeUtf8(data){
  let out=''
  for(let i=0;i<data.length;){
    const first=data[i++];let cp,n,min
    if(first<0x80){cp=first;n=0;min=0}
    else if(first>=0xc2&&first<=0xdf){cp=first&31;n=1;min=0x80}
    else if(first>=0xe0&&first<=0xef){cp=first&15;n=2;min=0x800}
    else if(first>=0xf0&&first<=0xf4){cp=first&7;n=3;min=0x10000}
    else throw Error('Invalid UTF-8')
    if(i+n>data.length)throw Error('Truncated UTF-8')
    while(n--){const next=data[i++];if((next&0xc0)!==0x80)throw Error('Invalid UTF-8 continuation');cp=(cp<<6)|(next&63)}
    if(cp<min||cp>0x10ffff||(cp>=0xd800&&cp<=0xdfff))throw Error('Invalid UTF-8 code point')
    out+=String.fromCodePoint(cp)
  }
  return out
}
const fields={weather:'observedAt',forecast:'issuedAt',hrv:'measuredAt',sleep:'endedAt',nightHistory:'generatedAt'}
function validateSnapshot(raw,now){
  const p=JSON.parse(raw)
  if(!p||Array.isArray(p)||p.schema!==1||Object.keys(p).some(k=>k!=='schema'&&!own(fields,k)))throw Error('Invalid snapshot schema')
  const base=parseSnapshot(raw,now),detail=parseDetailSnapshot(raw,now)
  const parsed={weather:base.weather,hrv:base.hrv,sleep:base.sleep,forecast:detail.forecast,nightHistory:detail.nights}
  for(const [key,stamp] of Object.entries(fields))if(Object.prototype.hasOwnProperty.call(p,key)){
    if(!p[key]||!whole(p[key][stamp],1,MAX_SAFE)||!parsed[key])throw Error('Invalid or expired snapshot component')
  }
  if(p.weather&&base.weather.temp===null)throw Error('Missing weather temperature')
  if(p.forecast&&(!Array.isArray(p.forecast.hours)||p.forecast.hours.length>24))throw Error('Invalid forecast bounds')
  return p
}
function receipt(raw){
  if(raw===null||raw===undefined)return {revisionMs:0,watermarks:{}}
  if(typeof raw!=='string'||raw.length>WIRE.MAX_SNAPSHOT)throw Error('Invalid stored snapshot')
  const p=JSON.parse(raw)
  if(!p||p.schema!==1)throw Error('Invalid stored schema')
  const meta=p._bridge
  if(meta&&(!whole(meta.revisionMs,1,MAX_SAFE)||!whole(meta.crc32,0,0xffffffff)||
    !whole(meta.size,1,WIRE.MAX_SNAPSHOT)||!meta.watermarks||typeof meta.watermarks!=='object'||Array.isArray(meta.watermarks)))throw Error('Invalid stored receipt')
  const watermarks={}
  for(const [key,stamp] of Object.entries(fields)){
    const at=Math.max(p[key]?.[stamp]||0,meta?.watermarks[key]||0)
    if(!whole(at,0,MAX_SAFE))throw Error('Invalid stored timestamp')
    if(at)watermarks[key]=at
  }
  return {...(meta||{revisionMs:0}),watermarks}
}

/** store.read(): string|null, store.replace(string): verify temp, rename over live file or throw.
 * One bounded in-memory transfer, no polling timer. reset() on disconnect/app destruction.
 * receive() must only be fed by the future authenticated Dashboards-specific channel adapter.
 */
export function createSnapshotReceiver({store,now=()=>Date.now()}){
  let active=null
  const reply=(f,type,offset,argument=0)=>encodeFrame({type,id:f.id,offset,argument,revisionMs:f.revisionMs})
  const fail=(f,reason)=>reply(f,WIRE.ERROR,reason)
  const ack=(f,offset)=>reply(f,WIRE.ACK,offset,f.type)
  return {
    reset(){active=null},
    receive(input){
      let f;try{f=decodeFrame(input)}catch(_){return null}
      const time=now()
      if(!whole(time,1,MAX_SAFE)||Math.abs(time-f.revisionMs)>WIRE.LIFETIME_MS)return fail(f,WIRE.EXPIRED)
      if(active&&time-active.started>=WIRE.LIFETIME_MS)active=null
      if(f.type===WIRE.BEGIN){
        if(f.offset<1)return fail(f,WIRE.INVALID_FRAME)
        if(active){
          if(f.id===active.id&&f.revisionMs===active.revisionMs&&f.offset===active.total&&f.argument===active.checksum)return ack(f,active.offset)
          return fail(f,WIRE.BUSY)
        }
        let last;try{last=receipt(store.read())}catch(_){return fail(f,WIRE.STORAGE)}
        if(f.revisionMs<last.revisionMs)return fail(f,WIRE.STALE)
        const committed=f.revisionMs===last.revisionMs
        if(committed&&(f.argument!==last.crc32||f.offset!==last.size))return fail(f,WIRE.STALE)
        active={id:f.id,revisionMs:f.revisionMs,total:f.offset,checksum:f.argument,started:time,last,
          offset:committed?f.offset:0,committed,buffer:committed?null:new Uint8Array(f.offset)}
        return ack(f,active.offset)
      }
      const a=active
      if(!a||f.id!==a.id||f.revisionMs!==a.revisionMs){
        // A lost COMMIT acknowledgement can be retried after receiver/app restart.
        if(f.type===WIRE.COMMIT){
          let last;try{last=receipt(store.read())}catch(_){return fail(f,WIRE.STORAGE)}
          if(last.revisionMs===f.revisionMs&&last.crc32===f.argument&&last.size===f.offset)return ack(f,f.offset)
        }
        return fail(f,WIRE.UNKNOWN_TRANSFER)
      }
      if(f.type===WIRE.ABORT){
        if(f.offset||f.argument)return fail(f,WIRE.INVALID_FRAME)
        active=null;return ack(f,0)
      }
      if(f.type===WIRE.DATA){
        if(f.argument||a.committed||f.offset+f.payload.length>a.total)return fail(f,WIRE.INVALID_FRAME)
        if(f.offset<a.offset){
          if(f.offset+f.payload.length>a.offset||f.payload.some((v,i)=>a.buffer[f.offset+i]!==v))return fail(f,WIRE.INTEGRITY)
          return ack(f,f.offset+f.payload.length)
        }
        if(f.offset!==a.offset)return fail(f,WIRE.OUT_OF_ORDER)
        a.buffer.set(f.payload,f.offset);a.offset+=f.payload.length;return ack(f,a.offset)
      }
      if(f.type!==WIRE.COMMIT)return fail(f,WIRE.INVALID_FRAME)
      if(f.offset!==a.total||f.argument!==a.checksum||a.offset!==a.total)return fail(f,WIRE.OUT_OF_ORDER)
      if(a.committed){active=null;return ack(f,a.total)}
      if(crc32(a.buffer)!==a.checksum){active=null;return fail(f,WIRE.INTEGRITY)}
      let p
      try{p=validateSnapshot(decodeUtf8(a.buffer),time/1000)}catch(_){active=null;return fail(f,WIRE.INVALID_SNAPSHOT)}
      const watermarks={...a.last.watermarks}
      for(const [key,stamp] of Object.entries(fields))if(p[key]){
        if(p[key][stamp]<(watermarks[key]||0)){active=null;return fail(f,WIRE.STALE)}
        watermarks[key]=p[key][stamp]
      }
      p._bridge={revisionMs:f.revisionMs,crc32:a.checksum,size:a.total,watermarks}
      const saved=JSON.stringify(p)
      // The display parser's 16 KiB bound also covers the small persisted receipt.
      if(utf8Size(saved)>WIRE.MAX_SNAPSHOT){active=null;return fail(f,WIRE.INVALID_SNAPSHOT)}
      try{store.replace(saved)}catch(_){active=null;return fail(f,WIRE.STORAGE)}
      active=null;return ack(f,a.total)
    }
  }
}
