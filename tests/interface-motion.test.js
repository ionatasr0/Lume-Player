import test from 'node:test';
import assert from 'node:assert/strict';
import {horizontalDirection,bindTabSwipe,greetingPath,setupLogoGreeting,logoRestPath,playerBarHidden} from '../app/src/main/assets/www/interface-motion.js';

test('horizontal gestures switch by direction while ignoring short, vertical and hesitant pulls',()=>{
  assert.equal(horizontalDirection({dx:-100,dy:12}),1);assert.equal(horizontalDirection({dx:120,dy:5}),-1);
  assert.equal(horizontalDirection({dx:-45,dy:1,elapsed:100}),1);assert.equal(horizontalDirection({dx:45,dy:1,elapsed:800}),0);
  assert.equal(horizontalDirection({dx:-30,dy:0}),0);assert.equal(horizontalDirection({dx:-90,dy:95}),0);assert.equal(horizontalDirection({dx:NaN,dy:1}),0);
});

function swipeHarness() {
  const listeners=new Map(),actions=[],captures=[];let enabled=true,field=false,modal=false;
  globalThis.document={querySelector:()=>modal ? {} : null};
  const surface={addEventListener:(type,handler)=>listeners.set(type,handler),setPointerCapture:id=>captures.push(id),releasePointerCapture(){}};
  bindTabSwipe(surface,{enabled:()=>enabled,onSwipe:direction=>actions.push(direction)});
  const send=(type,extra={})=>{let prevented=false;listeners.get(type)?.({pointerId:1,clientX:150,clientY:50,timeStamp:0,pointerType:'touch',isPrimary:true,button:0,cancelable:true,target:{closest:()=>field ? {} : null},preventDefault:()=>{prevented=true;},stopImmediatePropagation(){},...extra});return prevented;};
  return {send,actions,captures,set enabled(value){enabled=value;},set field(value){field=value;},set modal(value){modal=value;}};
}

test('a lateral swipe changes one tab and suppresses its synthetic click',()=>{
  const h=swipeHarness();h.send('pointerdown');h.send('pointermove',{clientX:70,clientY:52,timeStamp:100});h.send('pointerup',{clientX:50,clientY:53,timeStamp:180});
  assert.deepEqual(h.actions,[1]);assert.deepEqual(h.captures,[1]);assert.equal(h.send('click'),true);
});

test('ordinary taps, vertical scrolling, cancelled gestures and form controls keep their behavior',()=>{
  let h=swipeHarness();h.send('pointerdown');h.send('pointerup',{timeStamp:80});assert.equal(h.send('click'),false);assert.deepEqual(h.actions,[]);
  h=swipeHarness();h.send('pointerdown');h.send('pointermove',{clientY:90,clientX:151});h.send('pointerup',{clientX:30,clientY:150,timeStamp:200});assert.deepEqual(h.actions,[]);assert.deepEqual(h.captures,[]);
  h=swipeHarness();h.send('pointerdown');h.send('pointermove',{clientX:60});h.send('pointercancel',{clientX:20,timeStamp:100});assert.deepEqual(h.actions,[]);
  for(const option of ['field','modal']){h=swipeHarness();h[option]=true;h.send('pointerdown');h.send('pointerup',{clientX:0,timeStamp:100});assert.deepEqual(h.actions,[]);}
});

test('turning off tab swipes takes effect during a pending gesture',()=>{
  const h=swipeHarness();h.send('pointerdown');h.enabled=false;h.send('pointerup',{clientX:0,timeStamp:100});assert.deepEqual(h.actions,[]);
});

test('the lower bar yields to the compact layout and music sheet, with explicit collapse independent',()=>{
  assert.equal(playerBarHidden({layoutMode:'expanded',sheetOpen:false,collapsed:false}),false);
  assert.equal(playerBarHidden({layoutMode:'compact',sheetOpen:false,collapsed:false}),true);
  assert.equal(playerBarHidden({layoutMode:'expanded',sheetOpen:true,collapsed:false}),true);
  assert.equal(playerBarHidden({layoutMode:'expanded',sheetOpen:false,collapsed:true}),true);
});

test('the logo greeting changes shape, ends at rest and honors disabled motion',()=>{
  const callbacks=new Map();let sequence=0,enabled=true;
  globalThis.document={hidden:false};
  globalThis.requestAnimationFrame=callback=>{callbacks.set(++sequence,callback);return sequence;};
  globalThis.cancelAnimationFrame=id=>callbacks.delete(id);
  const values=[];const path={setAttribute:(name,value)=>values.push(value)};
  const greeting=setupLogoGreeting({paths:[path],enabled:()=>enabled});
  greeting.greet();const first=callbacks.get(sequence);callbacks.delete(sequence);first(performance.now()+300);
  assert.notEqual(values.at(-1),logoRestPath);assert.notEqual(greetingPath(.2),greetingPath(.4));assert.doesNotMatch(greetingPath(.4),/NaN|Infinity/);
  const final=callbacks.get(sequence);callbacks.delete(sequence);final(performance.now()+1400);assert.equal(values.at(-1),logoRestPath);assert.equal(callbacks.size,0);
  enabled=false;greeting.greet();assert.equal(callbacks.size,0);assert.equal(values.at(-1),logoRestPath);
});
