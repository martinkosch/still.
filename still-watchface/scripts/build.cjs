#!/usr/bin/env node
// Build one face or the full collection with the official installed Zeus CLI.
const fs=require('node:fs');
const path=require('node:path');
const {spawnSync}=require('node:child_process');
const root=path.resolve(__dirname,'..');
const names=['essential','analog','health','everyday','home','dashboards'];
const arg=process.argv[2]||'all';
if(arg!=='all'&&!names.includes(arg)){console.error('Usage: node scripts/build.cjs [essential|analog|health|everyday|home|dashboards|all]');process.exit(2);}
const opts={stdio:'inherit',shell:process.platform==='win32'};
const check=spawnSync('zeus',['--version'],opts);
if(check.error||check.status!==0){console.error('Zeus CLI is not available. Install it: npm install -g @zeppos/zeus-cli');process.exit(1);}
function walk(d){return fs.existsSync(d)?fs.readdirSync(d,{withFileTypes:true}).flatMap(f=>f.isDirectory()?walk(path.join(d,f.name)):[path.join(d,f.name)]):[];}
for(const face of arg==='all'?names:[arg]){
  const dir=face==='dashboards'?path.join(root,'dashboards'):path.join(root,'faces',face);
  console.log(`\n=== still. ${face} ===`);
  const before=new Map(walk(path.join(dir,'dist')).filter(p=>p.endsWith('.zab')).map(p=>[p,fs.statSync(p).mtimeMs]));
  const result=spawnSync('zeus',['build'],{cwd:dir,...opts});
  if(result.error||result.status!==0){console.error(`Build failed: ${face}. See Zeus output above.`);process.exit(1);}
  const files=walk(path.join(dir,'dist')).filter(p=>p.endsWith('.zab')&&(!before.has(p)||fs.statSync(p).mtimeMs!==before.get(p)));
  if(!files.length){console.error(`No newly generated .zab found in ${face} project dist; inspect the Zeus output.`);process.exit(1);}
  const out=path.join(root,'dist',face);fs.mkdirSync(out,{recursive:true});
  files.forEach((f,i)=>{const dest=path.join(out,`${i+1}-${path.basename(f)}`);fs.copyFileSync(f,dest);console.log(`Package: ${path.relative(root,dest)}`);});
}
console.log('Build complete. Validate first on Essential. Do not treat compilation alone as a hardware test.');
