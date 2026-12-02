// Real receiver and filesystem adapter, with an in-memory disk and Kotlin-generated wire fixtures.
const fs=require('node:fs'),path=require('node:path'),vm=require('node:vm'),assert=require('node:assert/strict'),crypto=require('node:crypto')
const root=path.resolve(__dirname,'..'),app=path.join(root,'dashboards')
const context=vm.createContext({Uint8Array,ArrayBuffer,DataView,Date,JSON,Number})
const cache=new Map()
async function load(file){
  if(cache.has(file))return cache.get(file)
  const module=new vm.SourceTextModule(fs.readFileSync(file,'utf8'),{context,identifier:file});cache.set(file,module)
  await module.link((spec,m)=>spec.startsWith('@')?cache.get(spec):load(path.resolve(path.dirname(m.identifier),spec)));await module.evaluate();return module
}
;(async()=>{
  const {WIRE:W,encodeFrame,decodeFrame,crc32,decodeUtf8,createSnapshotReceiver}=(await load(path.join(app,'shared/bridge.js'))).namespace
  const {createSnapshotStore,SNAPSHOT_FILE}=(await load(path.join(app,'shared/bridge-storage.js'))).namespace
  const tests=[],interop=[]
  const revision=1796125800000
  const weather=(at=revision/1000-60)=>({schema:1,weather:{observedAt:at,tempC:8,windKmh:0,rainPct:0,condition:'cloudy'}})
  const frame=(type,offset=0,argument=0,payload=undefined,id=0xfedcba98,revisionMs=revision)=>encodeFrame({type,id,offset,argument,revisionMs,payload})
  function disk(initial=null){
    const files=new Map(initial===null?[]:[[SNAPSHOT_FILE,initial]]),operations=[]
    const api={fault:null,files,operations,
      statSync({path:p}){if(api.fault==='stat')throw Error('stat failure');return files.has(p)?{size:Buffer.byteLength(files.get(p))}:undefined},
      readFileSync({path:p}){if(api.fault==='read')throw Error('read failure');if(!files.has(p))throw Error('not found');return files.get(p)},
      writeFileSync({path:p,data}){operations.push('write');if(api.fault==='write')throw Error('disk full');files.set(p,api.fault==='partial'?data.slice(0,-1):data)},
      renameSync({oldPath,newPath}){operations.push('rename');if(api.fault==='rename')throw Error('rename failed');assert(files.has(oldPath));files.set(newPath,files.get(oldPath));files.delete(oldPath)},
      rmSync({path:p}){operations.push('remove-temp');assert.notEqual(p,SNAPSHOT_FILE);files.delete(p)}}
    return api
  }
  function setup(initial=null){
    const storage=disk(initial),clock={now:revision}
    const make=()=>createSnapshotReceiver({store:createSnapshotStore(storage),now:()=>clock.now})
    return {storage,clock,make,receiver:make(),raw:()=>storage.files.get(SNAPSHOT_FILE)}
  }
  function request(receiver,packet){const raw=receiver.receive(packet);assert(raw);return decodeFrame(raw)}
  function begin(receiver,raw,rev=revision,id=0xfedcba98){const b=Buffer.from(raw);return request(receiver,frame(W.BEGIN,b.length,crc32(b),undefined,id,rev))}
  function send(receiver,input,rev=revision,id=0xfedcba98){
    const raw=typeof input==='string'?input:JSON.stringify(input),b=Buffer.from(raw)
    const first=begin(receiver,raw,rev,id);if(first.type===W.ERROR)return first
    for(let offset=first.offset;offset<b.length;offset+=31){const end=Math.min(b.length,offset+31)
      const ack=request(receiver,frame(W.DATA,offset,0,b.subarray(offset,end),id,rev));assert.equal(ack.type,W.ACK);assert.equal(ack.offset,end)}
    return request(receiver,frame(W.COMMIT,b.length,crc32(b),undefined,id,rev))
  }
  async function test(name,fn){await fn();tests.push(name)}

  await test('CRC and little-endian vector agree with the independent specification',()=>{
    assert.equal(crc32(Buffer.from('123456789')),0xcbf43926)
    const raw=encodeFrame({type:1,id:0x89abcdef,offset:12,argument:0xfedcba98,revisionMs:0x01020304050607})
    assert.equal(Buffer.from(raw).toString('hex'),'53544c3101000000efcdab890c00000098badcfe0706050403020100')
    assert.equal(decodeFrame(raw).id,0x89abcdef)
  })
  await test('strict UTF-8 handles split multibyte data and rejects invalid code points',()=>{
    const text='Grün · 夜 🌲';assert.equal(decodeUtf8(Buffer.from(text)),text)
    for(const bad of [[0xc0,0x80],[0xed,0xa0,0x80],[0xf4,0x90,0x80,0x80],[0xe2,0x82],[0x80],[0xc2,0x41]])assert.throws(()=>decodeUtf8(new Uint8Array(bad)))
  })
  await test('weather commits through temp/readback/rename and preserves real zeros',()=>{
    const s=setup();assert.equal(send(s.receiver,weather()).type,W.ACK)
    const p=JSON.parse(s.raw());assert.equal(p.weather.rainPct,0);assert.equal(p.weather.windKmh,0)
    assert.equal(p._bridge.revisionMs,revision);assert.equal(p._bridge.watermarks.weather,weather().weather.observedAt)
    assert.deepEqual(s.storage.operations,['write','rename','remove-temp'])
  })
  await test('no disk writes happen for partial, cancelled or disconnected transfers',()=>{
    for(const mode of ['partial','abort','disconnect']){
      const initial=JSON.stringify(weather()),s=setup(initial),raw=JSON.stringify(weather()),b=Buffer.from(raw)
      begin(s.receiver,raw);request(s.receiver,frame(W.DATA,0,0,b.subarray(0,20)))
      if(mode==='abort')assert.equal(request(s.receiver,frame(W.ABORT)).type,W.ACK)
      if(mode==='disconnect')s.receiver.reset()
      const result=request(s.receiver,frame(W.COMMIT,b.length,crc32(b)))
      assert.equal(result.type,W.ERROR);assert.equal(s.raw(),initial);assert.equal(s.storage.operations.length,0)
    }
  })
  await test('duplicate chunks are idempotent and conflicting or out-of-order chunks are rejected',()=>{
    const s=setup(),raw=JSON.stringify(weather()),b=Buffer.from(raw);begin(s.receiver,raw)
    const data=frame(W.DATA,0,0,b.subarray(0,20));assert.equal(request(s.receiver,data).offset,20)
    assert.equal(request(s.receiver,data).offset,20)
    const bad=Buffer.from(b.subarray(0,20));bad[0]^=1
    assert.equal(request(s.receiver,frame(W.DATA,0,0,bad)).offset,W.INTEGRITY)
    assert.equal(request(s.receiver,frame(W.DATA,21,0,b.subarray(21,30))).offset,W.OUT_OF_ORDER)
    assert.equal(begin(s.receiver,raw).offset,20)
    assert.equal(send(s.receiver,raw).type,W.ACK)
  })
  await test('wrong session and overlapping transfer cannot replace or steal pending data',()=>{
    const s=setup(),raw=JSON.stringify(weather());begin(s.receiver,raw)
    assert.equal(begin(s.receiver,raw,revision,123).offset,W.BUSY)
    assert.equal(request(s.receiver,frame(W.DATA,0,0,Buffer.from('x'),123)).offset,W.UNKNOWN_TRANSFER)
    assert.equal(send(s.receiver,raw).type,W.ACK)
  })
  await test('wire corruption, truncation, reserved bits and oversized lengths are rejected',()=>{
    const s=setup(),valid=frame(W.BEGIN,10)
    const malformed=[valid.slice(0,27),new Uint8Array([...valid,1]),valid.slice(),valid.slice(),valid.slice(),valid.slice()]
    malformed[2][0]=0;malformed[3][5]=1;malformed[4][4]=99;malformed[5][6]=255
    for(const p of malformed)assert.equal(s.receiver.receive(p),null)
    assert.throws(()=>frame(W.DATA,0,0,new Uint8Array(1025)))
    assert.equal(request(s.receiver,frame(W.BEGIN,0)).offset,W.INVALID_FRAME)
    assert.equal(s.storage.operations.length,0)
  })
  await test('failed checksum never reaches disk',()=>{
    const s=setup(JSON.stringify(weather())),original=s.raw(),b=Buffer.from(JSON.stringify(weather()));begin(s.receiver,b.toString())
    const corrupt=Buffer.from(b);corrupt[0]^=1
    request(s.receiver,frame(W.DATA,0,0,corrupt))
    assert.equal(request(s.receiver,frame(W.COMMIT,b.length,crc32(b))).offset,W.INTEGRITY)
    assert.equal(s.raw(),original);assert.equal(s.storage.operations.length,0)
  })
  await test('expired transfers release pending state for a new transfer',()=>{
    const s=setup(),raw=JSON.stringify(weather());begin(s.receiver,raw);s.clock.now+=W.LIFETIME_MS+1
    assert.equal(request(s.receiver,frame(W.DATA,0,0,Buffer.from('x'))).offset,W.EXPIRED)
    assert.equal(send(s.receiver,weather(),s.clock.now,2).type,W.ACK)
  })
  await test('invalid JSON, schema, UTF-8, future and expired components preserve the cache',()=>{
    const values=['{','[]','null','{"schema":2}','{"schema":1,"path":"../../bad"}',
      '{"schema":1,"__proto__":{}}',JSON.stringify(weather(revision/1000-21601)),JSON.stringify(weather(revision/1000+121)),
      JSON.stringify({schema:1,weather:{observedAt:revision/1000}}),
      JSON.stringify({schema:1,hrv:{kind:'stress',measuredAt:revision/1000-1,ms:56}}),
      JSON.stringify({schema:1,hrv:{kind:'nightly',measuredAt:revision/1000-129601,ms:56}})]
    for(const value of values){const s=setup(JSON.stringify(weather())),old=s.raw();assert.equal(send(s.receiver,value).offset,W.INVALID_SNAPSHOT);assert.equal(s.raw(),old)}
    const s=setup(),b=new Uint8Array([0xc0,0x80]);request(s.receiver,frame(W.BEGIN,2,crc32(b)))
    request(s.receiver,frame(W.DATA,0,0,b));assert.equal(request(s.receiver,frame(W.COMMIT,2,crc32(b))).offset,W.INVALID_SNAPSHOT)
  })
  await test('storage write, partial write, rename and read failures never acknowledge a commit',()=>{
    for(const fault of ['write','partial','rename','stat','read']){
      const initial=JSON.stringify(weather()),s=setup(initial);s.storage.fault=fault
      assert.equal(send(s.receiver,weather()).offset,W.STORAGE);assert.equal(s.raw(),initial)
      assert(!s.storage.files.has('snapshot-v1.pending'))
    }
  })
  await test('replay protection and timestamp watermarks survive a restart and an empty replacement',()=>{
    const s=setup();assert.equal(send(s.receiver,weather()).type,W.ACK)
    let receiver=s.make();assert.equal(send(receiver,weather(),revision-1).offset,W.STALE)
    s.clock.now+=10;assert.equal(send(receiver,{schema:1},s.clock.now).type,W.ACK)
    assert.equal(JSON.parse(s.raw()).weather,undefined)
    receiver=s.make();s.clock.now+=10
    assert.equal(send(receiver,weather(revision/1000-120),s.clock.now).offset,W.STALE)
    assert.equal(send(s.make(),weather(revision/1000-30),s.clock.now).type,W.ACK)
  })
  await test('lost COMMIT acknowledgement can be retried after app restart without another write',()=>{
    const s=setup(),raw=JSON.stringify(weather()),b=Buffer.from(raw);assert.equal(send(s.receiver,raw).type,W.ACK)
    const n=s.storage.operations.length
    assert.equal(request(s.make(),frame(W.COMMIT,b.length,crc32(b))).type,W.ACK)
    assert.equal(send(s.make(),raw).type,W.ACK);assert.equal(s.storage.operations.length,n)
    assert.equal(send(s.make(),weather(revision/1000-10)).offset,W.STALE)
  })
  await test('weather refresh does not change timestamps or revive expired HRV',()=>{
    const p={...weather(),hrv:{kind:'nightly',measuredAt:revision/1000-1000,ms:56}},s=setup()
    assert.equal(send(s.receiver,p).type,W.ACK);s.clock.now+=10
    p.weather.observedAt+=1;assert.equal(send(s.make(),p,s.clock.now).type,W.ACK)
    assert.equal(JSON.parse(s.raw()).hrv.measuredAt,p.hrv.measuredAt)
    p.hrv.measuredAt=revision/1000-129601;s.clock.now+=10
    assert.equal(send(s.make(),p,s.clock.now).offset,W.INVALID_SNAPSHOT)
  })
  await test('corrupt persisted receipts fail closed',()=>{
    for(const raw of ['{','{"schema":2}',JSON.stringify({...weather(),_bridge:{revisionMs:-1}})]){
      const s=setup(raw);assert.equal(send(s.receiver,weather()).offset,W.STORAGE);assert.equal(s.raw(),raw)
    }
  })
  await test('oversized snapshots are rejected before allocation and before file replacement',()=>{
    const s=setup(),packet=frame(W.BEGIN,1),view=new DataView(packet.buffer)
    view.setUint32(12,W.MAX_SNAPSHOT+1,true);assert.equal(s.receiver.receive(packet),null)
    const p={...weather(),forecast:{issuedAt:revision/1000-60,hours:Array.from({length:25},(_,i)=>({at:revision/1000+i*60,tempC:8}))}}
    assert.equal(send(s.receiver,p).offset,W.INVALID_SNAPSHOT);assert.equal(s.storage.operations.length,0)
  })
  await test('app lifecycle prepares an idle receiver and discards pending state on destruction',async()=>{
    const storage=disk();let definition
    context.App=value=>{definition=value}
    const keys=['statSync','readFileSync','writeFileSync','renameSync','rmSync']
    cache.set('@zos/fs',new vm.SyntheticModule(keys,function(){for(const key of keys)this.setExport(key,storage[key])},{context}))
    await load(path.join(app,'app.js'));definition.onCreate()
    assert.equal(storage.operations.length,0)
    const receiver=definition.globalData.snapshotReceiver;assert(receiver)
    // The global clock is real; no Bluetooth or filesystem access is needed to prepare/destroy.
    receiver.reset();definition.onDestroy();assert.equal(definition.globalData.snapshotReceiver,null)
    assert.equal(storage.operations.length,0)
  })

  const fixtureDir=process.argv[2]
  if(fixtureDir){
    for(const name of ['weather','full','empty']){
      const source=fs.readFileSync(path.join(fixtureDir,name+'.json')),f=JSON.parse(source),s=setup();s.clock.now=f.revisionMs
      for(const row of f.frames){const actual=s.receiver.receive(Buffer.from(row.request,'base64'));assert(actual);assert.equal(Buffer.from(actual).toString('base64'),row.ack,name)}
      const actual=JSON.parse(s.raw());delete actual._bridge;assert.deepEqual(actual,JSON.parse(f.snapshot))
      interop.push({name,packets:f.frames.length,fixtureSha256:crypto.createHash('sha256').update(source).digest('hex')})
    }
  }
  const report={hostCases:tests.length,cases:tests,kotlinInterop:interop,physicalWatch:'NOT RUN',bluetoothAdapter:'NOT IMPLEMENTED'}
  fs.mkdirSync(path.join(root,'dist'),{recursive:true});fs.writeFileSync(path.join(root,'dist/bridge-tests.json'),JSON.stringify(report,null,2)+'\n')
  console.log(`PASS: ${tests.length} bridge cases; ${interop.length} Kotlin encoder/frame/ACK fixtures; no watch or Bluetooth claims.`)
  if(!fixtureDir)console.log('Run bridge-test after the Android transfer tests to include Kotlin/JS interoperability.')
})().catch(error=>{console.error(error);process.exitCode=1})
