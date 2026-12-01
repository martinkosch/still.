// Test production phone bytes against the actual supplied watch-side parser, not a second schema approximation.
import fs from 'node:fs';
import assert from 'node:assert/strict';
import path from 'node:path';
const dir=process.argv[2];
const src=fs.readFileSync('still-watchface/dashboards/shared/data.js','utf8');
const {parseSnapshot,parseDetailSnapshot}=await import('data:text/javascript;base64,'+Buffer.from(src).toString('base64'));
const now=Number(fs.readFileSync(path.join(dir,'now.txt'),'utf8'));
function read(name){const raw=fs.readFileSync(path.join(dir,name+'.json'),'utf8');assert.ok(Buffer.byteLength(raw)<=16384);assert.ok(!/latitude|longitude|location|deviceId|address|auth|token/i.test(raw));return {...parseSnapshot(raw,now),...parseDetailSnapshot(raw,now)};}
let d=read('full');assert.equal(d.weather.temp,8);assert.equal(d.weather.feelsLike,5);assert.equal(d.weather.rain,0);assert.equal(d.weather.wind,12);assert.equal(d.weather.condition,'partly-cloudy');assert.equal(d.weather.low,4);assert.equal(d.weather.high,10);assert.equal(d.forecast.sunrise,480);assert.equal(d.forecast.sunset,990);assert.equal(d.forecast.hours.length,2);assert.equal(d.forecast.hours[0].rain,0);assert.equal(d.forecast.hours[0].wind,0);assert.equal(d.forecast.hours[0].feels,null);assert.equal(d.forecast.hours[1].feels,7);assert.equal(d.forecast.hours[1].rain,null);assert.equal(d.sleep.avgHr,60);assert.equal(d.hrv,null);assert.equal(d.nights.days.length,7);assert.equal(d.nights.days[6].duration,450);assert.equal(d.nights.days[0].duration,null);
for(const name of ['empty','stale','future']){d=read(name);assert.equal(d.weather,null);assert.equal(d.nights,null);assert.equal(d.sleep,null)}
d=read('partial');for(const k of ['feelsLike','rain','wind','low','high'])assert.equal(d.weather[k],null);assert.equal(d.nights,null);
for(const name of ['daychange','zonechange']){d=read(name);assert.equal(d.weather.low,null);assert.equal(d.weather.high,null);assert.equal(d.forecast.sunrise,null);assert.equal(d.forecast.sunset,null)}
d=read('nightonly');assert.equal(d.weather,null);assert.equal(d.nights.days[6].avgHr,60);assert.equal(d.hrv,null);
d=read('hrv');assert.equal(d.hrv.ms,60);assert.equal(d.hrv.measuredAt,d.sleep.endedAt);assert.equal(d.sleep.hrv,60);assert.equal(d.nights.days[6].hrv,60);
console.log('PASS: actual v0.2.8 watch parser reads all Kotlin-generated wire fixtures; no fake zero, no health when absent, date/zone freshness, bounded JSON');
