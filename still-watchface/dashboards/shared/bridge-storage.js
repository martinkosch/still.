// The watch's native filesystem behavior still needs physical-device verification.
// Never delete the live snapshot before rename. No path is accepted from a packet.
export const SNAPSHOT_FILE='snapshot-v1.json'
const PENDING_FILE='snapshot-v1.pending'
export function createSnapshotStore(fs){
  function removePending(){try{fs.rmSync({path:PENDING_FILE})}catch(_){}}
  return {
    read(){
      const stat=fs.statSync({path:SNAPSHOT_FILE})
      if(!stat)return null
      if(!Number.isInteger(stat.size)||stat.size<1||stat.size>16384)throw Error('Invalid cached snapshot size')
      const raw=fs.readFileSync({path:SNAPSHOT_FILE,options:{encoding:'utf8'}})
      if(typeof raw!=='string')throw Error('Unreadable snapshot')
      return raw
    },
    replace(raw){
      try{
        fs.writeFileSync({path:PENDING_FILE,data:raw,options:{encoding:'utf8'}})
        if(fs.readFileSync({path:PENDING_FILE,options:{encoding:'utf8'}})!==raw)throw Error('Incomplete snapshot write')
        fs.renameSync({oldPath:PENDING_FILE,newPath:SNAPSHOT_FILE})
      }finally{removePending()}
    }
  }
}
