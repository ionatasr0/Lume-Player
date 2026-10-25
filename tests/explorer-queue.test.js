import test from 'node:test';
import assert from 'node:assert/strict';
import {createExplorerQueue,shuffled} from '../app/src/main/assets/www/explorer-queue.js';
const rows=n=>Array.from({length:n},(_,i)=>({name:`song ${i}.flac`,uri:`content://media/${i}`,audio:true,location:{kind:'media',volume:'external_primary',path:'Music/',id:i}}));
const deferred=()=>{let resolve;const promise=new Promise(r=>resolve=r);return {promise,resolve};};
const tick=()=>new Promise(r=>setTimeout(r,0));
test('timed preview preserves correlation only for the initial publish, without importing',async()=>{
 const files=rows(45),seen=[],tokens=[],trace={token:'xp-test',startedAt:1};
 const q=createExplorerQueue({getTracks:()=>[],preview:async(ns,token)=>{tokens.push(token);return {ids:ns.map(n=>'ext-'+n.location.id)};},onPlay:(list,start,options)=>seen.push(options)});
 await q.play({entries:files,trace});assert.ok(tokens.every(t=>t==='xp-test'));assert.equal(seen[0].trace,trace);assert.ok(seen.slice(1).every(o=>!o.trace));
});
test('chosen track plays after one lookup while the next batch is still pending; folders over 1000 remain complete',async()=>{
 const files=rows(1205),gate=deferred(),calls=[],played=[];
 const q=createExplorerQueue({getTracks:()=>[],preview:async nodes=>{calls.push(nodes);if(calls.length===2)await gate.promise;return {ids:nodes.map(n=>'ext-'+n.location.id)};},onPlay:(list,start,opts)=>played.push({list,start,opts})});
 const run=q.play({entries:files,chosen:files[600],origin:'Rock'});await tick();
 assert.equal(calls[0].length,1);assert.equal(calls[0][0].location.id,600);assert.equal(played[0].start,'ext-600');assert.equal(played[0].list.length,1);assert.equal(played[0].opts.origin,'Rock');
 gate.resolve();await run;const last=played.at(-1);assert.equal(last.list.length,1205);assert.equal(new Set(last.list.map(t=>t.id)).size,1205);assert.equal(last.list[600].id,'ext-600');assert.ok(calls.slice(1).every(c=>c.length<=40));
});
test('late preview from an obsolete Play cannot replace the newest queue',async()=>{
 const files=rows(2),gate=deferred(),seen=[];let calls=0;
 const q=createExplorerQueue({getTracks:()=>[],preview:async nodes=>{if(++calls===1)await gate.promise;return {ids:nodes.map(n=>'ext-'+n.location.id)};},onPlay:(list,start,opts)=>seen.push({start,...opts})});
 const first=q.play({entries:files,chosen:files[0]});await tick();await q.play({entries:[files[1]],chosen:files[1]});gate.resolve();await first;
 assert.ok(seen.length>0);assert.ok(seen.every(x=>x.start==='ext-1'));
});
test('library IDs are reused and full shuffle includes every item without a second shuffle',async()=>{
 const files=rows(15),seen=[],previewed=[];const known={id:'canonical',nativeSource:{uri:files[3].uri},title:'Edited title'};
 const q=createExplorerQueue({random:()=>0,getTracks:()=>[known],preview:async nodes=>{previewed.push(...nodes);return {ids:nodes.map(n=>'ext-'+n.location.id)};},onPlay:(list,start,opts)=>seen.push({list,start,opts})});
 await q.play({entries:files,shuffle:true});const last=seen.at(-1);assert.equal(last.list.length,15);assert.equal(last.opts.shuffle,true);assert.equal(last.opts.baseOrder[3],'canonical');assert.equal(last.list.find(t=>t.id==='canonical').title,'Edited title');assert.equal(previewed.length,14);assert.equal(shuffled(files,()=>0).length,15);
});
test('streaming playback starts the chosen track and later fills the captured folder even after navigation changes',async()=>{
 const files=rows(105),gate=deferred(),seen=[];
 const q=createExplorerQueue({getTracks:()=>[],preview:async ns=>({ids:ns.map(n=>'ext-'+n.location.id)}),onPlay:(list,start)=>seen.push({list,start})});
 const run=q.play({entries:files.slice(0,10),chosen:files[4],loadEntries:()=>gate.promise});await tick();assert.equal(seen[0].start,'ext-4');assert.equal(seen[0].list.length,1);gate.resolve(files);await run;assert.equal(seen.at(-1).list.length,105);
});
test('manual queue replacement rejects pending folder batches and does not reinsert removed items',async()=>{
 const files=rows(90),seen=[];const q=createExplorerQueue({getTracks:()=>[],preview:async ns=>({ids:ns.map(n=>'ext-'+n.location.id)}),onPlay:(list,start,opts)=>{seen.push(list.length);return opts.initial;}});
 await q.play({entries:files});assert.deepEqual(seen,[1,41]);
});

test('cancelled preview releases prepared IDs that were never published',async()=>{
 const files=rows(1),gate=deferred(),released=[];const q=createExplorerQueue({getTracks:()=>[],preview:async()=>{await gate.promise;return {ids:['ext-0']};},release:ids=>released.push(...ids),onPlay:()=>assert.fail('cancelled Play must not publish')});
 const run=q.play({entries:files});q.cancel();gate.resolve();await run;assert.deepEqual(released,['ext-0']);
});
