// Shared native Zepp OS watchface runtime. No timers, network, or active sensor starts.
// Generated face entry points inline this file to keep each Zeus project standalone.
const N = hmUI.show_level.ONLY_NORMAL;
const A = hmUI.show_level.ONLY_AOD !== undefined ? hmUI.show_level.ONLY_AOD : hmUI.show_level.ONAL_AOD;
let listeners = [];
let refreshers = [];
let widgets = [];
let active = false;
let lang = 'en';
function resolve(v) {
  if (typeof v === 'string') {
    if (v === '@N') return N;
    if (v === '@A') return A;
    if (v.indexOf('@align.') === 0) return hmUI.align[v.slice(7)];
    if (v.indexOf('@data.') === 0) return hmUI.data_type[v.slice(6)];
    return v.replace(/\$lang/g, lang);
  }
  if (Array.isArray(v)) return v.map(resolve);
  if (v && typeof v === 'object') { const o = {}; Object.keys(v).forEach(k => { o[k] = resolve(v[k]); }); return o; }
  return v;
}
function sensor(name) {
  try { return hmSensor.createSensor(hmSensor.id[name]); } catch (_) { return null; }
}
function subscribe(s, name, cb) {
  if (!s || typeof s.addEventListener !== 'function') return;
  try {
    const e = hmSensor.event[name];
    if (e === undefined) return;
    s.addEventListener(e, cb);
    listeners.push([s,e,cb]);
  } catch (_) { /* refresh on resume remains available */ }
}
function clearListeners() {
  listeners.forEach(([s,e,cb]) => { try { s.removeEventListener(e,cb); } catch (_) {} });
  listeners = [];
}
function visible(w, flag) { if (w) w.setProperty(hmUI.prop.VISIBLE, !!flag); }
function refresh() { if (active) refreshers.forEach(fn => { try { fn(); } catch (_) {} }); }
function cachedValue(def, widget) {
  const s = sensor(def.source);
  const dash = hmUI.createWidget(hmUI.widget.IMG, resolve(def.empty));
  widgets.push(dash);
  const read = () => {
    let value = null;
    try {
      if (s && def.source === 'HEART') {
        const n = s.last;
        if (typeof n === 'number' && isFinite(n) && n > 0 && n <= 250) value = String(Math.round(n));
      } else if (s && def.source === 'BATTERY') {
        const n = s.current;
        if (typeof n === 'number' && isFinite(n) && n >= 0 && n <= 100) value = String(Math.round(n));
      }
    } catch (_) { value = null; }
    widget.setProperty(hmUI.prop.TEXT, value === null ? '' : value + (def.unit ? 'u' : ''));
    visible(widget, value !== null); visible(dash, value === null);
  };
  read();
  refreshers.push(read);
  if (def.source === 'HEART') subscribe(s,'LAST',()=>{ if (active) read(); });
  if (def.source === 'BATTERY') subscribe(s,'CHANGE',()=>{ if (active) read(); });
}
function batteryBar(def, w) {
  const s = sensor('BATTERY');
  const read = () => {
    let n; try { n = s && s.current; } catch (_) {}
    const valid = typeof n === 'number' && isFinite(n) && n >= 0 && n <= 100;
    visible(w, valid);
    if (valid) w.setProperty(hmUI.prop.SRC, 'bar/' + Math.round(n/10) + '.png');
  };
  read(); refreshers.push(read); subscribe(s,'CHANGE',()=>{ if (active) read(); });
}
function weatherGuard(def, w) {
  const s = sensor('WEATHER');
  const dash = hmUI.createWidget(hmUI.widget.IMG, resolve(def.empty));
  widgets.push(dash);
  const read = () => {
    let valid = false;
    try { const f = s && s.getForecastWeather(); valid = !!(f && f.forecastData && f.forecastData.count > 0 && f.forecastData.data && f.forecastData.data.length > 0); } catch (_) {}
    visible(w, valid); visible(dash, !valid);
  };
  read(); refreshers.push(read);
}
WatchFace({
  onInit() {},
  build() {
    clearListeners(); refreshers = []; widgets = [];
    active = true;
    try { lang = hmSetting.getLanguage() === 7 ? 'de' : 'en'; } catch (_) { lang = 'en'; }
    let is12 = false;
    try { is12 = hmSetting.getTimeFormat() === 0; } catch (_) {}
    FACE.forEach(def => {
      const p = resolve(def.params);
      if (def.kind === 'IMG_TIME' && !is12) {
        ['am_x','am_y','am_sc_path','am_tc_path','am_en_path','pm_x','pm_y','pm_sc_path','pm_tc_path','pm_en_path'].forEach(k => delete p[k]);
      }
      const w = hmUI.createWidget(hmUI.widget[def.kind], p); widgets.push(w);
      if (def.source === 'BAR') batteryBar(def,w);
      else if (def.source === 'WEATHER') weatherGuard(def,w);
      else if (def.source) cachedValue(def,w);
    });
    if (hmUI.widget.WIDGET_DELEGATE !== undefined) {
      widgets.push(hmUI.createWidget(hmUI.widget.WIDGET_DELEGATE, {
        resume_call() { active = true; refresh(); },
        pause_call() { active = false; }
      }));
    }
  },
  onDestroy() { active = false; clearListeners(); refreshers = []; widgets = []; }
});
