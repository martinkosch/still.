import {makeDetail} from '../shared/ui.js'
import {readDashboard} from '../shared/sensors.js'
Page({build(){makeDetail('sleep-week',readDashboard('sleep',true))}})
