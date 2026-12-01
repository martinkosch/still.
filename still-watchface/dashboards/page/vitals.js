import {makeDetail} from '../shared/ui.js'
import {readDashboard} from '../shared/sensors.js'
Page({build(){makeDetail('vitals',readDashboard('vitals',true))}})
