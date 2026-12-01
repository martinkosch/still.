// SPDX-License-Identifier: AGPL-3.0-or-later
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');
const assert = require('node:assert/strict');
const root = path.join(__dirname, '..');
const config = JSON.parse(fs.readFileSync(path.join(root,'app.json')));
assert.equal(config.app.appType,'watchface');
assert.deepEqual(config.permissions,[]);
const target = config.targets['active2-round'];
assert.equal(target.designWidth,466);
assert.deepEqual(target.platforms.map(p=>p.deviceSource),[8913152,8913153,8913155,8913159,10092800,10092801,10092803,10092807]);
const widgets=[];
const types={IMG:'IMG',IMG_TIME:'IMG_TIME',IMG_DATE:'IMG_DATE',TEXT_IMG:'TEXT_IMG',FILL_RECT:'FILL_RECT'};
const ui={widget:types,show_level:{ONLY_NORMAL:1,ONAL_AOD:2},align:{LEFT:1,CENTER_H:2},data_type:{STEP:1,BATTERY:2},createWidget(type,options){widgets.push({type,options});}};
vm.runInNewContext(fs.readFileSync(path.join(root,target.module.watchface.path+'.js'),'utf8'),{hmUI:ui,WatchFace(face){face.build();}});
assert.equal(widgets.filter(w=>w.type==='IMG_TIME').length,2);
assert.equal(widgets.filter(w=>w.type==='IMG_DATE').length,1);
assert.equal(widgets.filter(w=>w.type==='TEXT_IMG').length,2);
assert.deepEqual(widgets.filter(w=>w.options.show_level & 2).map(w=>w.type),['FILL_RECT','IMG_TIME']);
assert.equal(widgets.find(w=>w.type==='IMG_TIME' && w.options.show_level===2).options.second_array,undefined);
for (const {options} of widgets) {
  for (const [k,v] of Object.entries(options)) {
    for (const item of (Array.isArray(v)?v:[v])) if (typeof item==='string' && item.endsWith('.png')) assert.ok(fs.existsSync(path.join(root,'assets','active2-round',item)),`${k}: ${item}`);
  }
  if ('w' in options) assert.ok(options.x>=0 && options.y>=0 && options.x+options.w<=466 && options.y+options.h<=466);
}
for(const p of [config.app.icon,...config.app.cover]) assert.ok(fs.existsSync(path.join(root,'assets','active2-round',p)));
console.log('PASS: watchface JS mock build, asset references, exact device targets, no permissions, minute-only AOD widget set. Not a Zepp runtime test.');
