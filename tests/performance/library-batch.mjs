// Paired comparison of the exact build-42 planning loop and the current production planner.
// Node CPU microbenchmark; excludes IndexedDB/native I/O and does not claim Android frame times.
import {execFileSync} from 'node:child_process';
import {performance} from 'node:perf_hooks';
import {writeFileSync,mkdirSync} from 'node:fs';
import path from 'node:path';
import assert from 'node:assert/strict';
import {mergeLibraryRecord,planLibraryBatch} from '../../app/src/main/assets/www/android-library-engine.js';
const base='a7431834efef5b35ee346b30f9780be94f14b690';
const source=execFileSync('git',['show',`${base}:app/src/main/assets/www/app.js`],{encoding:'utf8'});
const start=source.indexOf('  const updates=[],seen=new Set();',source.indexOf('async function commitLibraryBatch'));
const end=source.indexOf('  if(!updates.length)return;',start);
assert.ok(start>0&&end>start);
const loop=new Function('entries','state','mergeLibraryRecord','toRecord',source.slice(start,end)+'\nreturn updates;');
const toRecord=({url,artwork,...record})=>record;
const original=(entries,tracks)=>loop(entries,{tracks},mergeLibraryRecord,toRecord);
const candidate=(entries,tracks)=>planLibraryBatch(entries,tracks,toRecord);
const percentile=(a,p)=>[...a].sort((x,y)=>x-y)[Math.ceil(a.length*p)-1];
const results=[],realNow=Date.now;Date.now=()=>1_700_000_000_000;
try{
 for(const size of [2000,10000,50000]){
  const tracks=Array.from({length:size},(_,i)=>({id:'t'+i,contentHash:'quick:'+i,title:'Faixa '+i,artist:'Artista',album:'Álbum',kind:'audio',format:'FLAC',fileName:i+'.flac',nativeSource:{provider:'mediastore',uri:'content://test/'+i},addedAt:1}));
  const entries=Array.from({length:50},(_,i)=>{const old=tracks[(size-1-(i*197)%size+size)%size];return i%5===0?{...old,id:'new'+i,contentHash:'new:'+i,title:'Nova'}:i%5===1?{...old,id:'alias'+i,title:'Atualizada'}:{...old,title:'Atualizada'};});
  assert.deepEqual(candidate(entries,tracks),original(entries,tracks));
  for(let i=0;i<6;i++){original(entries,tracks);candidate(entries,tracks);}
  const before=[],after=[];
  for(let i=0;i<25;i++)for(const name of i%2?['after','before']:['before','after']){const at=performance.now();(name==='before'?original:candidate)(entries,tracks);(name==='before'?before:after).push(performance.now()-at);}
  const stats=a=>({n:a.length,medianMs:percentile(a,.5),p95Ms:percentile(a,.95),samplesMs:a});
  results.push({tracks:size,batch:50,before:stats(before),after:stats(after),ratio:percentile(before,.5)/percentile(after,.5)});
 }
}finally{Date.now=realNow;}
const report={base,node:process.version,scope:'paired synchronous batch planning only; exact original loop loaded from git',iterations:25,results};
const out=process.env.ONDA_BATCH_REPORT||'build/evolution42/library-batch.json';mkdirSync(path.dirname(out),{recursive:true});writeFileSync(out,JSON.stringify(report,null,2)+'\n');
console.log(JSON.stringify(report));
