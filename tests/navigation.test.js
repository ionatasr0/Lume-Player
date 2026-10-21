import test from 'node:test';
import assert from 'node:assert/strict';
import {miniPlayerVisible,mainPlaylist,bindSectionSwipe,setupSectionNavigation} from '../app/src/main/assets/www/navigation.js';

test('the mini-player follows the section and active track, including compact mode',()=>{
  assert.equal(miniPlayerVisible({section:'settings',hasTrack:true}),true);
  assert.equal(miniPlayerVisible({section:'home',hasTrack:true}),true);
  assert.equal(miniPlayerVisible({section:'files',hasTrack:true}),true);
  assert.equal(miniPlayerVisible({section:'files',hasTrack:true,expanded:true}),false);
  assert.equal(miniPlayerVisible({section:'files',hasTrack:false}),false);
});

test('the home playlist honors an explicit choice and safely falls back after deletion',()=>{
  const records=[{id:'a',trackIds:['x']},{id:'b',trackIds:['y']}];
  assert.equal(mainPlaylist(records,'b'),records[1]);assert.equal(mainPlaylist(records,'removed'),records[0]);
  assert.equal(mainPlaylist(records,'@queue'),null);assert.equal(mainPlaylist([],null),null);
  assert.deepEqual(records,[{id:'a',trackIds:['x']},{id:'b',trackIds:['y']}]);
});

function swipeHarness(){
  const listeners=new Map(),actions=[];let enabled=true,field=false;
  const surface={addEventListener:(name,fn)=>listeners.set(name,fn),setPointerCapture(){},releasePointerCapture(){}};
  bindSectionSwipe(surface,{enabled:()=>enabled,onSwipe:direction=>actions.push(direction),viewportWidth:()=>390});
  const send=(type,extra={})=>{
    let prevented=false;
    listeners.get(type)?.({pointerId:1,clientX:180,clientY:100,timeStamp:0,pointerType:'touch',isPrimary:true,button:0,cancelable:true,target:{closest:()=>field?{}:null},preventDefault(){prevented=true;},stopImmediatePropagation(){},...extra});
    return prevented;
  };
  return {send,actions,set enabled(value){enabled=value;},set field(value){field=value;}};
}

test('a horizontal page swipe switches once and consumes the following synthetic click',()=>{
  const h=swipeHarness();h.send('pointerdown');assert.equal(h.send('pointermove',{clientX:90,clientY:103,timeStamp:100}),true);
  h.send('pointerup',{clientX:70,clientY:105,timeStamp:180});h.send('pointerup',{clientX:50,timeStamp:200});
  assert.deepEqual(h.actions,[1]);assert.equal(h.send('click'),true);
});

test('volume, seek controls, tab strips, scrolling and OS edge gestures keep their ownership',()=>{
  let h=swipeHarness();h.field=true;h.send('pointerdown');h.send('pointerup',{clientX:50,timeStamp:100});assert.deepEqual(h.actions,[]);
  h=swipeHarness();h.send('pointerdown');h.send('pointermove',{clientX:182,clientY:135});h.send('pointerup',{clientX:60,clientY:200,timeStamp:200});assert.deepEqual(h.actions,[]);
  for(const x of [5,385]){h=swipeHarness();h.send('pointerdown',{clientX:x});h.send('pointerup',{clientX:150,timeStamp:100});assert.deepEqual(h.actions,[]);}
  h=swipeHarness();h.send('pointerdown',{pointerType:'mouse'});h.send('pointerup',{clientX:40,timeStamp:100});assert.deepEqual(h.actions,[]);
});

test('cancellation and disabling gestures during a drag never navigate',()=>{
  let h=swipeHarness();h.send('pointerdown');h.send('pointermove',{clientX:60});h.send('pointercancel',{clientX:40});assert.deepEqual(h.actions,[]);
  h=swipeHarness();h.send('pointerdown');h.enabled=false;h.send('pointerup',{clientX:40,timeStamp:100});assert.deepEqual(h.actions,[]);
});

function element(section=null,role=null){
  const listeners=new Map(),attrs=new Map(role?[['role',role]]:[]),classes=new Set();
  return {dataset:{section},hidden:false,inert:false,tabIndex:0,
    classList:{toggle(name,on){if(on)classes.add(name);else classes.delete(name);}},
    addEventListener:(name,fn)=>listeners.set(name,fn),setAttribute:(name,value)=>attrs.set(name,value),getAttribute:name=>attrs.get(name),removeAttribute:name=>attrs.delete(name),
    focus(){this.focused=true;},send(name,event={}){listeners.get(name)?.({preventDefault(){},...event});}
  };
}

test('switching screens restores independent scroll and keeps hidden panels inert',()=>{
  const panels={settings:element(),home:element(),files:element()},buttons=[element('settings','tab'),element('home','tab'),element('files','tab')],changes=[];
  let position=0;
  const nav=setupSectionNavigation({panels,buttons,motionEnabled:()=>false,onChange:value=>changes.push(value),readScroll:()=>position,writeScroll:value=>{position=value;}});
  assert.equal(panels.files.hidden,true);assert.equal(panels.files.inert,true);
  position=120;nav.show('files');assert.equal(position,0);assert.equal(panels.home.inert,true);
  position=490;nav.show('home');assert.equal(position,120);nav.show('files');assert.equal(position,490);
  assert.equal(nav.active,'files');assert.equal(buttons[2].getAttribute('aria-selected'),'true');
  assert.equal(panels.settings.inert,true);
  assert.equal(nav.show('invalid'),false);assert.deepEqual(changes,['home','files','home','files']);
});

test('visible navigation works with keyboard and section swipes stop at the boundaries',()=>{
  const panels={settings:element(),home:element(),files:element()},buttons=[element('settings','tab'),element('home','tab'),element('files','tab')];
  const nav=setupSectionNavigation({panels,buttons,motionEnabled:()=>false,onChange(){},readScroll:()=>0,writeScroll(){}});
  nav.step(-1);assert.equal(nav.active,'settings');nav.step(-1);assert.equal(nav.active,'settings');buttons[0].send('keydown',{key:'ArrowRight'});assert.equal(nav.active,'home');assert.equal(buttons[1].focused,true);
  nav.step(1);assert.equal(nav.active,'files');nav.step(1);assert.equal(nav.active,'files');buttons[2].send('keydown',{key:'Home'});assert.equal(nav.active,'settings');
});

test('experimental catalog is an optional fourth screen reachable by swipe and keyboard',()=>{
 const order=['settings','home','files','online'];
 const panels=Object.fromEntries(order.map(id=>[id,element()])),buttons=order.map(id=>element(id,'tab'));
 const nav=setupSectionNavigation({panels,buttons,order,motionEnabled:()=>false,onChange(){},readScroll:()=>0,writeScroll(){}});
 nav.show('files');nav.step(1);assert.equal(nav.active,'online');assert.equal(panels.online.hidden,false);assert.equal(panels.files.hidden,true);
 buttons[3].send('keydown',{key:'Home'});assert.equal(nav.active,'settings');buttons[0].send('keydown',{key:'End'});assert.equal(nav.active,'online');
});
