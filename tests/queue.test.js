import test from 'node:test';
import assert from 'node:assert/strict';
import {restoreQueue,moveInQueue,removeFromQueue,addToQueue,playbackContext,cleanQueue} from '../app/src/main/assets/www/queue.js';
import {cleanAppearance,applyAppearance} from '../app/src/main/assets/www/appearance.js';
import {EQ_FREQUENCIES,cleanEqualizer} from '../app/src/main/assets/www/equalizer.js';
const tracks=[{id:'demo-a',demo:true},{id:'demo-b',demo:true},{id:'local-a'},{id:'local-b'},{id:'local-c'}];

test('legacy libraries start with imported songs and never auto-queue the bundled demos',()=>{
  const restored=restoreQueue({currentId:'demo-a'},tracks);
  assert.deepEqual(restored.queue,['local-a','local-b','local-c']);assert.equal(restored.currentId,'local-a');
  assert.equal(restoreQueue({},tracks.slice(0,2)).currentId,null);assert.deepEqual(restoreQueue({},tracks.slice(0,2)).queue,[]);
});
test('explicit empty and custom queues survive recovery without reinserting removed files',()=>{
  assert.deepEqual(restoreQueue({queue:[],currentId:'local-a'},tracks).queue,[]);
  const recovered=restoreQueue({queue:['local-c','local-a','removed','local-c'],baseQueue:['local-a','local-c','local-b'],currentId:'local-b',shuffle:true},tracks);
  assert.deepEqual(recovered.queue,['local-c','local-a']);assert.deepEqual(recovered.baseQueue,['local-a','local-c']);assert.equal(recovered.currentId,'local-b');assert.equal(recovered.shuffle,true);
});
test('demo songs stay in a queue when explicitly selected and unrelated demos stay out',()=>{
  assert.deepEqual(playbackContext(tracks.map(t=>t.id),tracks,'local-b'),['local-a','local-b','local-c']);
  assert.deepEqual(playbackContext(tracks.map(t=>t.id),tracks,'demo-b'),['demo-b','local-a','local-b','local-c']);
  assert.deepEqual(restoreQueue({queue:['demo-b'],currentId:'demo-b'},tracks).queue,['demo-b']);
});
test('removing the current song edits only the queue and does not delete library records',()=>{
  const queue=['local-a','local-b','local-c'];assert.deepEqual(removeFromQueue(queue,'local-a'),['local-b','local-c']);assert.deepEqual(queue,['local-a','local-b','local-c']);assert.equal(tracks.length,5);
});
test('button and pointer reorder semantics share a bounded immutable queue',()=>{
  const queue=['a','b','c','d'];
  assert.deepEqual(moveInQueue(queue,'c',{direction:-1}),['a','c','b','d']);
  assert.deepEqual(moveInQueue(queue,'b',{targetId:'d',after:true}),['a','c','d','b']);
  assert.deepEqual(moveInQueue(queue,'d',{targetId:'a'}),['d','a','b','c']);
  assert.deepEqual(moveInQueue(queue,'a',{direction:-1}),queue);assert.deepEqual(moveInQueue(queue,'d',{direction:1}),queue);
  assert.deepEqual(moveInQueue(queue,'missing',{targetId:'a'}),queue);assert.deepEqual(queue,['a','b','c','d']);
});
test('add and play-next reuse an existing queue entry without duplicates',()=>{
  assert.deepEqual(addToQueue(['a','b','c'],'c',{currentId:'a',next:true}),['a','c','b']);
  assert.deepEqual(addToQueue(['b','c'],'a',{currentId:'removed',next:true}),['a','b','c']);
  assert.deepEqual(cleanQueue(['local-a','local-a',null,'missing'],tracks),['local-a']);
});
test('retired Glass preferences never reactivate and selected themes remain independent of audio',()=>{
  const root={dataset:{glass:'true'}};assert.deepEqual(cleanAppearance({theme:'unknown',glass:'true'}),{theme:'dark'});
  applyAppearance(root,{theme:'light',glass:true});assert.deepEqual(root.dataset,{theme:'light'});
  applyAppearance(root,{theme:'dark',glass:true});assert.deepEqual(root.dataset,{theme:'dark'});
});
test('the active equalizer keeps exactly ten bounded independent gains and validates its enabled flag',()=>{
  assert.equal(EQ_FREQUENCIES.length,10);assert.equal(EQ_FREQUENCIES[0],31);assert.equal(EQ_FREQUENCIES.at(-1),16000);
  const eq=cleanEqualizer({enabled:true,gains:[99,-99,2.5,'invalid',Infinity]});assert.equal(eq.enabled,true);assert.equal(eq.gains.length,10);assert.deepEqual(eq.gains.slice(0,5),[12,-12,2.5,0,0]);
  assert.equal(cleanEqualizer({enabled:'true'}).enabled,false);assert.equal(cleanEqualizer(null).enabled,false);
});


// Presentation must never label a mixed or unknown source as a single folder.
import {queuePresentation,manualQueueSnapshot,restoreManualQueue} from '../app/src/main/assets/www/android-queue-pages.js';
test('queue presentation separates current, future and previous without changing order',()=>{
 const ids=['a','b','c'],tracks=ids.map(id=>({id,title:id,nativeSource:{provider:'mediastore',volume:'external_primary',relativePath:'Music/Forró/'}}));
 const value=queuePresentation(ids,tracks,'b');assert.equal(value.current.id,'b');assert.deepEqual(value.next,['c']);assert.deepEqual(value.previous,['a']);assert.equal(value.folder,'Forró');assert.deepEqual(ids,['a','b','c']);
 assert.deepEqual(queuePresentation(ids,tracks,'c').next,[]);
});
test('queue presentation refuses invented folder provenance for mixed or missing sources',()=>{
 const tracks=[{id:'a',nativeSource:{provider:'mediastore',relativePath:'Music/A/'}},{id:'b',nativeSource:{provider:'mediastore',relativePath:'Music/B/'}}];
 assert.equal(queuePresentation(['a','b'],tracks,null).folder,null);assert.equal(queuePresentation(['a','x'],[{id:'a'}],null).folder,null);
});


test('manual queue provenance records only explicit members and survives a reordered bookmark',()=>{
 const record=manualQueueSnapshot(['a','b','c'],['c','c','missing']);assert.deepEqual(record.manual,['c']);assert.deepEqual(restoreManualQueue(record,['c','a','b']),['c']);
 assert.deepEqual(restoreManualQueue(record,['a','b']),[]);assert.deepEqual(restoreManualQueue(null,['a']),[]);
});
test('manual provenance does not infer additions in legacy or malformed settings',()=>{
 for(const record of [{manual:['a']},{version:2,queue:['a'],manual:['a']},{version:1,queue:['a','a'],manual:['a']},{version:1,queue:['a'],manual:[4]}])assert.deepEqual(restoreManualQueue(record,['a']),[]);
});
test('queue presentation labels explicit manual songs without reordering playback or borrowing their folder',()=>{
 const tracks=[{id:'a'},{id:'b',nativeSource:{provider:'mediastore',relativePath:'Music/Manual/'}},{id:'c',nativeSource:{provider:'mediastore',relativePath:'Music/Base/'}}];
 const ids=['a','b','c'],model=queuePresentation(ids,tracks,'a',['b']);assert.deepEqual(model.next,['b','c']);assert.deepEqual(model.manual,['b']);assert.deepEqual(model.automatic,['c']);assert.equal(model.folder,'Base');assert.deepEqual(ids,['a','b','c']);
});
test('removal and clearing prune provenance while playback advancement does not relabel other tracks',()=>{
 const record=manualQueueSnapshot(['a','b','c'],['b']);assert.deepEqual(manualQueueSnapshot(['a','c'],record.manual).manual,[]);assert.deepEqual(manualQueueSnapshot(['a'],[]).manual,[]);
 assert.deepEqual(queuePresentation(['a','b','c'],[{id:'a'},{id:'b'},{id:'c'}],'b',record.manual).manual,[]);
});
