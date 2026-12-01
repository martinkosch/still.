import {makeWidget} from './ui.js'
import {readDashboard} from './sensors.js'
// One minute clock and data refresh only while the widget is focused; no background tasks.
export function widgetLifecycle(kind){
  let render=null,timer=null,focused=false
  function stop(){focused=false;if(timer!==null){clearTimeout(timer);timer=null}}
  function update(){if(!focused||!render)return;try{render(readDashboard(kind))}catch(e){console.log('still dashboard refresh: '+String(e))}}
  function tick(){if(!focused)return;update();const delay=60000-(Date.now()%60000)+120;timer=setTimeout(tick,delay)}
  return {build(){stop();try{render=makeWidget(kind);render(readDashboard(kind))}catch(e){console.log('still dashboard build: '+String(e))}},onResume(){stop();focused=true;tick()},onPause(){stop()},onDestroy(){stop();render=null}}
}
