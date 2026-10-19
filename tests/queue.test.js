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
test('light and glass preferences are independent, validated and applied without audio state',()=>{
  const root={dataset:{}};assert.deepEqual(cleanAppearance({theme:'unknown',glass:'true'}),{theme:'dark',glass:false});
  applyAppearance(root,{theme:'light',glass:true});assert.deepEqual(root.dataset,{theme:'light',glass:'true'});
  applyAppearance(root,{theme:'dark',glass:true});assert.deepEqual(root.dataset,{theme:'dark',glass:'true'});
});
test('the active equalizer keeps exactly ten bounded independent gains and validates its enabled flag',()=>{
  assert.equal(EQ_FREQUENCIES.length,10);assert.equal(EQ_FREQUENCIES[0],31);assert.equal(EQ_FREQUENCIES.at(-1),16000);
  const eq=cleanEqualizer({enabled:true,gains:[99,-99,2.5,'invalid',Infinity]});assert.equal(eq.enabled,true);assert.equal(eq.gains.length,10);assert.deepEqual(eq.gains.slice(0,5),[12,-12,2.5,0,0]);
  assert.equal(cleanEqualizer({enabled:'true'}).enabled,false);assert.equal(cleanEqualizer(null).enabled,false);
});
