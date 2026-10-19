import test from 'node:test';
import assert from 'node:assert/strict';
import {createAudioEngine,clampVolume,stepVolume,buildWavePath} from '../app/src/main/assets/www/audio-engine.js';
import {classifySwipe,bindVerticalSwipe,animateSheet,sheetPull} from '../app/src/main/assets/www/player-motion.js';

class Media extends EventTarget {
  constructor(locked=false){super();this.locked=locked;this.level=1;this.silent=false;this.src='blob:current-track';this.currentTime=37;}
  get volume(){return this.locked ? 1 : this.level;}
  set volume(value){if(!this.locked)this.level=value;this.dispatchEvent(new Event('volumechange'));}
  get muted(){return this.silent;}
  set muted(value){this.silent=value;this.dispatchEvent(new Event('volumechange'));}
  load(){throw new Error('Controls must never reload the current track');}
}
function context({suspended=false,rejectResume=false}={}) {
  const state={sources:0,ramps:[],direct:0};
  const connect=()=>{};
  const parameter={value:1,cancelScheduledValues:()=>{},setValueAtTime(value){this.value=value;state.ramps.push(['instant',value]);},setTargetAtTime(value,time,smoothing){this.value=value;state.ramps.push(['ramp',value,smoothing]);}};
  const gain={gain:parameter,connect};
  const api={state:suspended ? 'suspended' : 'running',currentTime:5,destination:{},resume:async()=>{if(rejectResume)throw new Error('not unlocked');api.state='running';},createGain:()=>gain,createAnalyser:()=>({connect,getByteTimeDomainData:data=>data.fill(142)}),createMediaElementSource:()=>{state.sources++;return{connect};}};
  return {api,state,gain};
}

test('volume steps remain within 0–100% and do not accumulate floating-point errors',()=>{
  assert.equal(clampVolume(-.2),0);assert.equal(clampVolume(1.4),1);assert.equal(clampVolume(NaN),0);
  let value=.7;for(let i=0;i<6;i++)value=stepVolume(value,.05);assert.equal(value,1);
  assert.equal(stepVolume(.01,-.05),0);assert.equal(stepVolume(.99,.05),1);
});

test('native volume, mute and restore preserve position and the current media source',async()=>{
  const media=new Media();const ctx=context();
  const engine=createAudioEngine(media,{volume:.7,contextFactory:()=>ctx.api});
  assert.equal(engine.state().effectiveVolume,.7);
  await engine.activate();
  engine.setVolume(.35);assert.equal(media.volume,.35);assert.equal(ctx.gain.gain.value,1);
  engine.toggleMute();assert.equal(engine.state().effectiveVolume,0);assert.equal(engine.state().volume,.35);
  engine.toggleMute();assert.equal(engine.state().effectiveVolume,.35);
  engine.setVolume(0);engine.toggleMute();assert.equal(engine.state().effectiveVolume,.35);
  assert.equal(media.currentTime,37);assert.equal(media.src,'blob:current-track');
});

test('volume buttons unmute from zero in small steps, and native video changes are reflected',async()=>{
  const media=new Media();const ctx=context();const engine=createAudioEngine(media,{volume:.7,contextFactory:()=>ctx.api});await engine.activate();
  engine.toggleMute();engine.changeVolume(.05);assert.equal(engine.state().effectiveVolume,.05);
  media.volume=.32;assert.equal(engine.state().volume,.32);assert.equal(ctx.gain.gain.value,1);
  for(let i=0;i<40;i++)engine.changeVolume(.05);assert.equal(engine.state().volume,1);
  for(let i=0;i<40;i++)engine.changeVolume(-.05);assert.equal(engine.state().effectiveVolume,0);
});

test('browsers with locked media volume use a smooth gain fallback',async()=>{
  const media=new Media(true);const ctx=context();
  const engine=createAudioEngine(media,{volume:.75,contextFactory:()=>ctx.api});
  assert.equal(engine.state().nativeVolume,false);await engine.activate();assert.equal(ctx.gain.gain.value,.75);
  engine.setVolume(.25);assert.equal(ctx.gain.gain.value,.25);assert.equal(media.volume,1);assert.equal(engine.state().effectiveVolume,.25);
  assert.deepEqual(ctx.state.ramps.at(-1),['ramp',.25,.015]);
  engine.toggleMute();assert.equal(ctx.gain.gain.value,0);engine.toggleMute();assert.equal(ctx.gain.gain.value,.25);
});

test('the analyser connects the media only once across playback and track changes',async()=>{
  const media=new Media();const ctx=context();const engine=createAudioEngine(media,{contextFactory:()=>ctx.api});
  await Promise.all([engine.activate(),engine.activate()]);
  media.src='blob:another-track';await engine.activate();assert.equal(ctx.state.sources,1);
  const data=new Uint8Array(1024);assert.equal(engine.readWaveform(data),true);assert.equal(data[0],142);
  engine.toggleMute();assert.equal(engine.readWaveform(data),false);
  assert.equal(media.currentTime,37);
});

test('a rejected audio context does not reroute or silence native playback',async()=>{
  const media=new Media();const ctx=context({suspended:true,rejectResume:true});
  const engine=createAudioEngine(media,{volume:.6,contextFactory:()=>ctx.api});
  assert.equal(await engine.activate(),false);assert.equal(ctx.state.sources,0);assert.equal(media.volume,.6);
  assert.equal(media.src,'blob:current-track');assert.equal(media.currentTime,37);
});

test('the wave reflects actual signal energy and remains bounded, including silence',()=>{
  const silence=new Uint8Array(1024).fill(128);
  const sound=Uint8Array.from({length:1024},(_,i)=>i%2 ? 230 : 25);
  const silent=buildWavePath(silence);const loud=buildWavePath(sound,{phase:1});
  assert.notEqual(silent,loud);assert.doesNotMatch(loud,/NaN|Infinity/);
  const values=loud.match(/-?\d+(?:\.\d+)?/g).map(Number);
  for(let i=0;i<values.length;i+=2){assert.ok(values[i]>=0 && values[i]<=360);assert.ok(values[i+1]>=0 && values[i+1]<=28);}
  assert.equal(buildWavePath(null),'M0 14H360');
});

test('swipe recognition accepts intentional vertical pulls and rejects noise or horizontal gestures',()=>{
  assert.equal(classifySwipe({dx:5,dy:-100,elapsed:500}),'expand');
  assert.equal(classifySwipe({dx:5,dy:90,expanded:true}),'collapse');
  assert.equal(classifySwipe({dx:3,dy:-35,elapsed:50}),'expand');
  for(const input of [{dx:0,dy:-8},{dx:90,dy:-75},{dx:0,dy:-35,elapsed:600},{dx:0,dy:100},{dx:0,dy:-100,expanded:true}])assert.equal(classifySwipe(input),null);
});

function swipeSurface({blocked=false,handle=false,expanded=false}={}) {
  const callbacks=new Map();const end=[];let captures=0;
  const target={closest:selector=>selector==='[data-swipe-handle]' ? handle ? {} : null : blocked ? {} : null};
  const surface={addEventListener:(name,cb)=>callbacks.set(name,cb),setPointerCapture:()=>{captures++;},releasePointerCapture:()=>{}};
  globalThis.document={querySelector:()=>null};
  bindVerticalSwipe(surface,{isExpanded:()=>expanded,onDrag:()=>{},onEnd:result=>end.push(result)});
  return {end,get captures(){return captures;},emit:(type,values={})=>{const event={pointerId:1,pointerType:'touch',button:0,isPrimary:true,clientX:100,clientY:300,timeStamp:100,target,...values};callbacks.get(type)(event);}};
}

test('a swipe opens once and suppresses the synthetic click that would immediately close it',()=>{
  const surface=swipeSurface();surface.emit('pointerdown');assert.equal(surface.captures,0);
  surface.emit('pointermove',{clientY:210,timeStamp:200});surface.emit('pointerup',{clientY:190,timeStamp:260});
  assert.equal(surface.end.length,1);assert.equal(surface.end[0].action,'expand');assert.equal(surface.captures,1);
  let prevented=false,stopped=false;surface.emit('click',{preventDefault:()=>{prevented=true;},stopImmediatePropagation:()=>{stopped=true;}});
  assert.equal(prevented,true);assert.equal(stopped,true);
});

test('taps stay clickable, controls are excluded, and pointer cancellation never changes the mode',()=>{
  const tap=swipeSurface();tap.emit('pointerdown');tap.emit('pointerup',{timeStamp:130});assert.equal(tap.captures,0);assert.equal(tap.end[0].action,null);
  let blocked=false;tap.emit('click',{preventDefault:()=>{blocked=true;},stopImmediatePropagation:()=>{}});assert.equal(blocked,false);
  const slider=swipeSurface({blocked:true});slider.emit('pointerdown');slider.emit('pointermove',{clientY:160});slider.emit('pointerup',{clientY:100,timeStamp:300});assert.equal(slider.end.length,0);
  const cancelled=swipeSurface({expanded:true});cancelled.emit('pointerdown');cancelled.emit('pointermove',{clientY:410,timeStamp:230});cancelled.emit('pointercancel',{timeStamp:300});assert.equal(cancelled.end[0].action,null);
});

test('sheet animation uses the drag offset and respects reduced motion',()=>{
  const calls=[];const element={getBoundingClientRect:()=>({height:600}),animate:(frames,options)=>{calls.push({frames,options});return{finished:Promise.resolve()};}};
  assert.equal(animateSheet(element,{reduced:true}),null);assert.equal(calls.length,0);
  animateSheet(element,{opening:false,fromOffset:85});assert.equal(calls[0].frames[0].transform,'translateY(85px)');assert.equal(calls[0].frames[1].transform,'translateY(630px)');
  animateSheet(element,{opening:true});assert.equal(calls[1].frames[1].transform,'translateY(0px)');
});


test('sheet pulls follow the pointer with bounded resistance, rounded corners and scale',()=>{
  assert.deepEqual(sheetPull(-40,800),{offset:0,progress:0,scale:1,radius:0});
  const pull=sheetPull(100,800);assert.equal(pull.offset,100);assert.ok(pull.scale<1&&pull.scale>.96);assert.ok(pull.radius>0);
  const far=sheetPull(1400,800);assert.ok(far.offset<1400);assert.equal(far.progress,1);assert.equal(far.radius,30);
});
test('a paused short pull or an upward reversal does not close the player',()=>{
  assert.equal(classifySwipe({dx:0,dy:45,elapsed:1500,expanded:true,velocity:0,threshold:100}),null);
  assert.equal(classifySwipe({dx:0,dy:40,expanded:true,velocity:-1,threshold:100}),null);
  assert.equal(classifySwipe({dx:0,dy:40,expanded:true,velocity:1,threshold:100}),'collapse');
  assert.equal(classifySwipe({dx:0,dy:110,expanded:true,velocity:0,threshold:100}),'collapse');
});
test('sheet settling retains the live transform and curvature, and a flick exits faster',()=>{
  const calls=[],element={getBoundingClientRect:()=>({height:800}),animate:(frames,options)=>{calls.push({frames,options});return{};}};
  animateSheet(element,{opening:false,fromOffset:90,fromTransform:'translateY(90px) scale(.99)',fromRadius:'20px 20px 0 0',velocity:1.2});
  assert.equal(calls[0].frames[0].transform,'translateY(90px) scale(.99)');assert.equal(calls[0].frames[0].borderRadius,'20px 20px 0 0');assert.ok(calls[0].options.duration<300);
});

test('real touch dismissal survives WebView pointer cancellation and finishes once',()=>{
  const surface=swipeSurface({expanded:true,handle:true});
  surface.emit('pointerdown');
  const touch=(y)=>({identifier:9,clientX:100,clientY:y});
  surface.emit('touchstart',{touches:[touch(300)]});
  surface.emit('pointercancel',{clientY:315,timeStamp:120});
  assert.equal(surface.end.length,0,'native pointer cancellation must not discard the touch stream');
  let prevented=false;
  surface.emit('touchmove',{touches:[touch(410)],timeStamp:220,cancelable:true,preventDefault:()=>{prevented=true;}});
  assert.equal(prevented,true);
  surface.emit('touchend',{changedTouches:[touch(410)],timeStamp:270});
  surface.emit('pointerup',{clientY:410,timeStamp:271});
  assert.equal(surface.end.length,1);assert.equal(surface.end[0].action,'collapse');assert.equal(surface.end[0].dy,110);
});
test('touch sliders, horizontal page swipes and multitouch never accidentally dismiss',()=>{
  const touch=(x,y)=>({identifier:3,clientX:x,clientY:y});
  const slider=swipeSurface({blocked:true,expanded:true});slider.emit('touchstart',{touches:[touch(100,300)]});slider.emit('touchmove',{touches:[touch(100,450)]});slider.emit('touchend',{changedTouches:[touch(100,450)]});assert.equal(slider.end.length,0);
  const horizontal=swipeSurface({expanded:true});horizontal.emit('touchstart',{touches:[touch(100,300)]});horizontal.emit('touchmove',{touches:[touch(10,310)],timeStamp:200});horizontal.emit('touchend',{changedTouches:[touch(10,310)],timeStamp:300});assert.equal(horizontal.end[0].action,null);
  const pinch=swipeSurface({expanded:true});pinch.emit('touchstart',{touches:[touch(100,300)]});pinch.emit('touchmove',{touches:[touch(100,400)],timeStamp:200});pinch.emit('touchstart',{touches:[touch(100,400),{identifier:4,clientX:200,clientY:400}],timeStamp:210});assert.equal(pinch.end[0].action,null);assert.equal(pinch.end[0].cancelled,true);
});
