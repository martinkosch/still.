import * as fs from '@zos/fs'
import {createSnapshotReceiver} from './shared/bridge.js'
import {createSnapshotStore} from './shared/bridge-storage.js'

// Prepared receiver only. No Bluetooth channel is connected until routing/authentication is verified.
App({
  globalData:{},
  onCreate(){this.globalData.snapshotReceiver=createSnapshotReceiver({store:createSnapshotStore(fs)})},
  onDestroy(){this.globalData.snapshotReceiver?.reset();this.globalData.snapshotReceiver=null}
})
