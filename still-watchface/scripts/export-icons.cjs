#!/usr/bin/env node
// Offline compatibility exports; Sharp is already pinned in the watchface builder.
const fs = require('node:fs');
const path = require('node:path');
const crypto = require('node:crypto');
const assert = require('node:assert/strict');
const sharp = require('sharp');
const root = path.resolve(__dirname, '..');
const source = path.join(root, 'shared/icons');
const manifest = JSON.parse(fs.readFileSync(path.join(source, 'tabler-source.json')));
const upstream = path.join(source, 'upstream/tabler-outline');
const hash = data => crypto.createHash('sha256').update(data).digest('hex');
const license = fs.readFileSync(path.join(source, manifest.license_file));
assert.equal(hash(license), manifest.license_sha256);
for (const icon of manifest.icons) {
  assert.equal(hash(fs.readFileSync(path.join(upstream, icon.upstream_icon + '.svg'))), icon.upstream_sha256);
}
const target = JSON.parse(fs.readFileSync(path.join(root, 'shared/design.json'))).target;
const projects = ['essential', 'analog', 'health', 'everyday', 'home'].map(n => path.join(root, 'faces', n));
projects.push(path.join(root, 'dashboards'));

(async () => {
  const outputs = [];
  for (const project of projects) {
    const assets = path.join(project, 'assets', target);
    const icons = path.join(assets, 'icons');
    const requests = [];
    if (fs.existsSync(icons)) for (const file of fs.readdirSync(icons).filter(n => n.endsWith('.png'))) {
      requests.push([path.join(icons, file), file.replace(/-\d+\.png$|\.png$/, '')]);
    }
    if (project.endsWith('dashboards')) {
      const weather = path.join(assets, 'weather');
      for (const file of fs.readdirSync(weather).filter(n => n.endsWith('.png'))) {
        requests.push([path.join(weather, file), file === 'feels-like.png' ? 'hand' : 'weather-' + file.slice(0, -4)]);
      }
    } else if (fs.existsSync(path.join(assets, 'weather-symbol.png'))) {
      requests.push([path.join(assets, 'weather-symbol.png'), 'weather']);
    }
    for (const [file, name] of requests) {
      const {width, height} = await sharp(file).metadata();
      const data = await sharp(fs.readFileSync(path.join(source, name + '.svg')), {density: 288})
        .resize(width, height, {fit: 'contain', background: {r: 0, g: 0, b: 0, alpha: 0}})
        .png().toBuffer();
      outputs.push([file, data]);
    }
    outputs.push([path.join(assets, 'licenses/tabler-icons-MIT.txt'), license]);
  }
  // Validate/render the entire subset before replacing any existing export.
  for (const [file, data] of outputs) {
    fs.mkdirSync(path.dirname(file), {recursive: true});
    fs.writeFileSync(file, data);
  }
  console.log(JSON.stringify({version: manifest.version, commit: manifest.commit,
    pngExports: outputs.length - projects.length, bundledLicenses: projects.length}));
})().catch(error => { console.error(error); process.exitCode = 1; });
