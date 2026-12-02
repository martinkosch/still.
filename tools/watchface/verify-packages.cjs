#!/usr/bin/env node
// Inspect the real Zeus archives; this does not execute Zepp bytecode.
'use strict';
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const crypto = require('node:crypto');
const JSZip = require('jszip');

const root = path.resolve(__dirname, '../../still-watchface');
const names = ['essential', 'analog', 'health', 'everyday', 'home', 'dashboards'];
const selection = process.argv[2] || 'all';
if (selection !== 'all' && !names.includes(selection)) {
  console.error(`Unknown project: ${selection}`);
  process.exit(2);
}
const design = JSON.parse(fs.readFileSync(path.join(root, 'shared/design.json')));
const hash = (data, algorithm = 'sha256') => crypto.createHash(algorithm).update(data).digest('hex');
const sorted = values => [...values].sort((a, b) => a - b);
const api = value => [...value.split('.').map(Number), 0, 0].slice(0, 3).join('.');
const readJSON = async (zip, name) => JSON.parse(await read(zip, name));

async function read(zip, name) {
  assert(zip.file(name), `Missing archive entry: ${name}`);
  const data = await zip.file(name).async('nodebuffer');
  assert(data.length, `Empty archive entry: ${name}`);
  return data;
}

async function archive(data) {
  const zip = await JSZip.loadAsync(data, { checkCRC32: true });
  for (const entry of Object.values(zip.files)) {
    assert(!entry.unsafeOriginalName || entry.unsafeOriginalName === entry.name,
      `Unsafe archive path: ${entry.unsafeOriginalName}`);
    assert(!entry.name.startsWith('/'), `Absolute archive path: ${entry.name}`);
    assert(!entry.name.endsWith('snapshot-v1.json'), 'A live package must not contain a demo snapshot');
  }
  return zip;
}

function filesUnder(dir, prefix = '') {
  return fs.readdirSync(dir, { withFileTypes: true }).flatMap(entry => {
    const relative = `${prefix}${entry.name}`;
    return entry.isDirectory() ? filesUnder(path.join(dir, entry.name), `${relative}/`) : [relative];
  });
}

async function verify(name) {
  const project = name === 'dashboards' ? path.join(root, name) : path.join(root, 'faces', name);
  const source = JSON.parse(fs.readFileSync(path.join(project, 'app.json')));
  const target = source.targets[design.target];
  assert(target, `Missing configured target: ${name}`);
  const expectedSources = sorted(design.deviceSources);
  assert.deepEqual(sorted(target.platforms.map(p => p.deviceSource)), expectedSources);
  assert.equal(source.app.appId, name === 'dashboards' ? design.dashboardAppId : design.faces[name]);

  const relative = `${name}/${name}.zab`;
  const data = fs.readFileSync(path.join(root, 'dist', relative));
  const outer = await archive(data);
  const manifest = await readJSON(outer, 'manifest.json');
  assert(!outer.file('.ip-package'), 'Compiler intermediates must be pruned');
  assert(!manifest.bundleInfo.csc, 'Manifest still references compiler intermediates');
  assert.equal(manifest.zpks.length, 1);
  const entry = manifest.zpks[0];
  assert.deepEqual(sorted(entry.platforms.map(p => p.deviceSource)), expectedSources);
  assert.deepEqual(entry.version, source.app.version);
  assert.equal(entry.appType, source.app.appType);
  const zpkData = await read(outer, entry.name);
  assert.equal(hash(zpkData, 'md5'), entry.md5, 'ZPK checksum differs from manifest');
  const zpk = await archive(zpkData);
  const device = await archive(await read(zpk, 'device.zip'));
  const side = await archive(await read(zpk, 'app-side.zip'));
  assert.deepEqual(Object.keys(side.files), ['app.json'], 'Unexpected phone-side executable content');

  for (const zip of [device, side]) {
    const app = await readJSON(zip, 'app.json');
    assert.deepEqual(app.app, source.app, 'Compiled app identity/version changed');
    assert.deepEqual(app.permissions, source.permissions);
    assert.deepEqual(app.module, target.module, 'Compiled routes/widgets changed');
    assert.deepEqual(sorted(app.platforms.map(p => p.deviceSource)), expectedSources);
    assert.equal(app.designWidth, design.resolution);
    assert.equal(app.debug, false);
    assert.equal(app.packageInfo.mode, 'production');
    assert.equal(app.runtime.apiVersion.target, source.runtime.apiVersion.target);
    for (const field of ['compatible', 'minVersion']) {
      assert.equal(api(app.runtime.apiVersion[field]), api(source.runtime.apiVersion[field]));
    }
  }

  const module = target.module;
  const paths = name === 'dashboards'
    ? [...module.page.pages, ...module['secondary-widget'].widgets.map(w => w.path)]
    : [module.watchface.path];
  for (const bin of ['app', ...paths]) await read(device, `${bin}.bin`);
  assert.equal(Object.keys(device.files).filter(p => p.endsWith('.bin')).length, paths.length + 1);
  assert(!Object.keys(device.files).some(p => p.endsWith('.js')), 'Uncompiled executable JS in device package');

  const assets = filesUnder(path.join(project, 'assets', design.target));
  for (const asset of assets) await read(device, `assets/${asset}`);
  await read(device, `assets/${source.app.icon}`);
  for (const cover of source.app.cover || []) await read(device, `assets/${cover}`);
  for (const widget of module['secondary-widget']?.widgets || []) {
    await read(device, `assets/${widget.preview}`);
    for (const language of Object.keys(source.i18n)) {
      const localized = widget.preview.replace('.png', `_${language}.png`);
      await read(device, `assets/${localized}`);
    }
  }
  const result = {
    name, file: relative, bytes: data.length, sha256: hash(data),
    appId: source.app.appId, version: source.app.version, appType: source.app.appType,
    deviceSources: expectedSources, apiTarget: source.runtime.apiVersion.target,
    permissions: source.permissions, bytecodeFiles: paths.length + 1,
    assetFiles: assets.length, secondaryWidgets: module['secondary-widget']?.widgets.length || 0,
    pages: module.page?.pages.length || 0, zpmVersion: manifest.bundleInfo.zpm,
    compilerIntermediates: false, archiveChecks: 'PASS'
  };
  console.log(`PASS ${name}: ${result.bytecodeFiles} bytecode files, ${assets.length} assets, ${expectedSources.length} targets`);
  return result;
}

(async () => {
  const packages = [];
  for (const name of selection === 'all' ? names : [selection]) packages.push(await verify(name));
  const out = path.join(root, 'dist', selection === 'all' ? '' : selection);
  const report = {
    verifiedAt: new Date().toISOString(), nodeVersion: process.version,
    zeusVersion: require('@zeppos/zeus-cli/package.json').version,
    toolchainLockSha256: hash(fs.readFileSync(path.join(__dirname, 'package-lock.json'))),
    archiveVerification: 'PASS', packages,
    simulator: 'NOT RUN', physicalWatch: 'NOT RUN',
    customSnapshotTransport: 'APPLICATION LAYER PREPARED; AUTHENTICATED DEVICE CHANNEL NOT IMPLEMENTED',
    limits: 'Archive checks do not establish device installation, native API behavior, visual layout or battery use.'
  };
  fs.writeFileSync(path.join(out, 'verification.json'), `${JSON.stringify(report, null, 2)}\n`);
  fs.writeFileSync(path.join(out, 'SHA256SUMS'), packages.map(p =>
    `${p.sha256}  ${selection === 'all' ? p.file : path.basename(p.file)}\n`).join(''));
  console.log(`Verified ${packages.length} installer(s); inventory and SHA256SUMS written to ${path.relative(root, out)}/`);
})().catch(error => { console.error(error); process.exitCode = 1; });
