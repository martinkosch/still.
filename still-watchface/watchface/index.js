// SPDX-License-Identifier: AGPL-3.0-or-later
// Zepp native watchface widgets: the OS updates time/date/counters without a JS timer.
const N = hmUI.show_level.ONLY_NORMAL;
const A = hmUI.show_level.ONAL_AOD;
const digits = prefix => Array.from({length: 10}, (_, i) => `${prefix}/${i}.png`);
const ui = (type, options) => hmUI.createWidget(type, options);
function image(src, x, y, w, h, show_level = N) {
  ui(hmUI.widget.IMG, {src, x, y, w, h, show_level});
}
function clock(prefix, show_level) {
  const array = digits(prefix);
  ui(hmUI.widget.IMG_TIME, {
    hour_startX: 75, hour_startY: 167, hour_array: array, hour_zero: 1,
    hour_space: 3, hour_align: hmUI.align.LEFT,
    hour_unit_en: `${prefix}/colon.png`, hour_unit_sc: `${prefix}/colon.png`, hour_unit_tc: `${prefix}/colon.png`,
    minute_startX: 240, minute_startY: 167, minute_array: array, minute_zero: 1,
    minute_space: 3, minute_align: hmUI.align.LEFT, minute_follow: 0,
    am_x: 197, am_y: 146, am_en_path: `${prefix}/am.png`, am_sc_path: `${prefix}/am.png`, am_tc_path: `${prefix}/am.png`,
    pm_x: 197, pm_y: 146, pm_en_path: `${prefix}/pm.png`, pm_sc_path: `${prefix}/pm.png`, pm_tc_path: `${prefix}/pm.png`,
    show_level
  });
}
function date() {
  const a = digits('small');
  ui(hmUI.widget.IMG_DATE, {
    month_startX: 176, month_startY: 107, month_zero: 1, month_space: 2, month_align: hmUI.align.LEFT,
    month_en_array: a, month_sc_array: a, month_tc_array: a,
    month_unit_en: 'small/dash.png', month_unit_sc: 'small/dash.png', month_unit_tc: 'small/dash.png',
    day_startX: 242, day_startY: 107, day_zero: 1, day_space: 2, day_align: hmUI.align.LEFT, day_follow: 0,
    day_en_array: a, day_sc_array: a, day_tc_array: a, show_level: N
  });
}
function counter(type, x, y, w, unit) {
  const options = {type, x, y, w, h: 38, font_array: digits('metric'), h_space: 1,
    align_h: hmUI.align.CENTER_H, show_level: N};
  if (unit) Object.assign(options, {unit_en: unit, unit_sc: unit, unit_tc: unit});
  ui(hmUI.widget.TEXT_IMG, options);
}
function buildFace() {
  ui(hmUI.widget.FILL_RECT, {x: 0, y: 0, w: 466, h: 466, color: 0x000000, show_level: N | A});
  image('normal/wordmark.png', 183, 62, 100, 34);
  date();
  clock('normal', N);
  clock('aod', A);
  image('normal/steps.png', 151, 298, 26, 26);
  image('normal/battery.png', 290, 298, 26, 26);
  counter(hmUI.data_type.STEP, 85, 329, 158, null);
  counter(hmUI.data_type.BATTERY, 246, 329, 114, 'metric/percent.png');
}
WatchFace({build() { buildFace(); }});
