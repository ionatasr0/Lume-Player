import test from 'node:test';
import assert from 'node:assert/strict';
import {miniPlayerVisible,mainPlaylist,bindSectionSwipe,setupSectionNavigation,setupResponsiveNavigation,sectionOrder,sectionTab} from '../app/src/main/assets/www/navigation.js';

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
  assert.deepEqual(sectionOrder,['home','files','settings']);
  const library=element(),panels={home:element(),folders:library,files:library,settings:element(),search:library};
  const buttons=sectionOrder.map(id=>element(id,'tab'));
  const nav=setupSectionNavigation({panels,buttons,motionEnabled:()=>false,onChange(){},readScroll:()=>0,writeScroll(){}});
  nav.step(-1);assert.equal(nav.active,'home');assert.equal(panels.home.hidden,false);assert.equal(library.hidden,true);
  buttons[0].send('keydown',{key:'ArrowRight'});assert.equal(nav.active,'files');assert.equal(buttons[1].focused,true);
  assert.equal(library.hidden,false);assert.equal(panels.home.hidden,true);
  nav.step(1);assert.equal(nav.active,'settings');assert.equal(library.hidden,true);
  nav.step(1);assert.equal(nav.active,'settings');
  buttons[2].send('keydown',{key:'Home'});assert.equal(nav.active,'home');
});

test('folder/search routes keep independent scroll and select Home without joining the swipe order',()=>{
 const library=element(),panels={home:element(),folders:library,files:library,settings:element(),search:library};
 const buttons=sectionOrder.map(id=>element(id,'tab'));let position=0;
 const nav=setupSectionNavigation({panels,buttons,motionEnabled:()=>false,onChange(){},readScroll:()=>position,writeScroll:p=>{position=p;}});
 position=90;assert.equal(nav.show('folders'),true);assert.equal(position,0);assert.equal(library.hidden,false);assert.equal(buttons[0].getAttribute('aria-selected'),'true');
 position=140;nav.show('search');assert.equal(position,0);assert.equal(library.hidden,false);assert.equal(buttons[0].getAttribute('aria-selected'),'true');
 position=220;nav.show('folders');assert.equal(position,140);nav.show('search');assert.equal(position,220);
 nav.step(1);assert.equal(nav.active,'files');nav.step(1);assert.equal(nav.active,'settings');nav.step(-1);assert.equal(nav.active,'files');
 nav.show('home');assert.equal(position,90);assert.equal(sectionTab('folders'),'home');assert.equal(sectionTab('search'),'home');
});



test('rotation restores the pre-resize scroll, changes only aria orientation and releases listeners',()=>{
 const listeners=new Map(),mediaListeners=new Map(),frames=new Map(),attrs={},media={matches:false,addEventListener:(n,f)=>mediaListeners.set(n,f),removeEventListener:n=>mediaListeners.delete(n)};
 let next=0;const win={innerWidth:390,innerHeight:844,scrollY:480,matchMedia:()=>media,addEventListener:(n,f)=>listeners.set(n,f),removeEventListener:n=>listeners.delete(n),requestAnimationFrame:f=>{frames.set(++next,f);return next;},cancelAnimationFrame:n=>frames.delete(n),scrollTo:({top})=>{win.scrollY=top;}};
 const nav={setAttribute:(n,v)=>attrs[n]=v};const api=setupResponsiveNavigation({nav,win});assert.equal(attrs['aria-orientation'],'horizontal');
 win.innerWidth=844;win.innerHeight=390;media.matches=true;win.scrollY=35;listeners.get('scroll')();listeners.get('resize')();mediaListeners.get('change')();
 for(const f of frames.values())f();frames.clear();assert.equal(win.scrollY,480);assert.equal(attrs['aria-orientation'],'vertical');
 win.scrollY=725;listeners.get('scroll')();win.innerWidth=390;win.innerHeight=844;media.matches=false;listeners.get('resize')();for(const f of frames.values())f();
 assert.equal(win.scrollY,725);assert.equal(attrs['aria-orientation'],'horizontal');api.destroy();assert.equal(listeners.size,0);assert.equal(mediaListeners.size,0);
});

test('rail keyboard supports Up/Down without a separate navigation state',()=>{
 const library=element(),panels={home:element(),folders:library,files:library,settings:element(),search:library},buttons=sectionOrder.map(id=>element(id,'tab'));
 const nav=setupSectionNavigation({panels,buttons,motionEnabled:()=>false,onChange(){},readScroll:()=>0,writeScroll(){}});
 buttons[0].send('keydown',{key:'ArrowDown'});assert.equal(nav.active,'files');assert.equal(buttons[1].focused,true);
 buttons[1].send('keydown',{key:'ArrowUp'});assert.equal(nav.active,'home');assert.equal(buttons[0].focused,true);
});

test('Smooth navigation keeps destination opaque, cancels previous motion and restores scroll on rapid switches',()=>{
  const animations=[];
  function panel(){const el=element();el.style={};el.animate=(frames,options)=>{const a={frames,options,cancelled:false,cancel(){this.cancelled=true;},finished:new Promise(()=>{})};animations.push(a);return a;};return el;}
  const panels={home:panel(),files:panel(),settings:panel()};let position=80;
  const nav=setupSectionNavigation({panels,buttons:[],motionEnabled:()=>true,onChange(){},readScroll:()=>position,writeScroll:n=>{position=n;}});
  nav.show('files');position=250;nav.show('home');assert.equal(position,80);
  assert.equal(animations[0].cancelled,true);assert.equal(animations[1].frames[0].opacity,1);
  nav.show('files');assert.equal(position,250);assert.equal(panels.files.hidden,false);
  assert.equal(animations[1].cancelled,true);assert.equal(animations[2].options.duration,190);
});
