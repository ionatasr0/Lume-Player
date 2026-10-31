import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import {JSDOM} from 'jsdom';
import {setupWelcome} from '../app/src/main/assets/www/android-welcome.js';
const read=p=>fs.readFileSync(new URL('../'+p,import.meta.url),'utf8');
test('only the system splash gates startup; neither introduction is packaged',()=>{
  const main=read('app/src/main/java/com/interbus/ondaplayer/MainActivity.java');
  assert.match(main,/installSplashScreen\(this\)/);
  assert.match(main,/setKeepOnScreenCondition/);
  assert.doesNotMatch(main,/OndaLaunchHost|nativeLaunch/);
  const home=read('app/src/main/kotlin/com/interbus/ondaplayer/ComposeHomeHost.kt');
  assert.match(home,/onGloballyPositioned/);
  assert.doesNotMatch(home,/drawWithContent/,'a pre-draw splash gate must not wait for a draw callback');
  for(const file of ['android-launch.js','android-launch-early.js','android-launch.css'])assert.equal(fs.existsSync(new URL('../app/src/main/assets/www/'+file,import.meta.url)),false);
});
test('enabled unfinished reception never covers startup; explicit open preserves profile and scope',()=>{
  const dom=new JSDOM('<body></body>',{url:'https://onda.test',pretendToBeVisual:true});
  const doc=dom.window.document,storage=dom.window.localStorage;
  const profile={name:'Jooj',enabled:true,welcomed:false,scope:'folders',lastScan:123};
  storage.setItem('onda:profile',JSON.stringify(profile));
  let opened=0;dom.window.HTMLDialogElement.prototype.showModal=function(){opened++;this.open=true;};
  const timers=new Map();let sequence=0;
  const realSet=globalThis.setTimeout,realClear=globalThis.clearTimeout;
  globalThis.setTimeout=(fn,ms)=>{const id=++sequence;timers.set(id,{fn,ms});return id;};globalThis.clearTimeout=id=>timers.delete(id);
  try{
    const controls=setupWelcome({doc,storage,bridge:{},getTracks:()=>[]});
    for(const [id,t]of [...timers])if(t.ms<60000){timers.delete(id);t.fn();}
    assert.equal(opened,0);assert.deepEqual(JSON.parse(storage.getItem('onda:profile')),profile);
    assert.equal([...timers.values()].filter(t=>t.ms===60000).length,1);
    Object.defineProperty(doc,'hidden',{configurable:true,value:true});doc.dispatchEvent(new dom.window.Event('visibilitychange'));
    assert.equal([...timers.values()].filter(t=>t.ms===60000).length,0,'no greeting wakeups in background');
    Object.defineProperty(doc,'hidden',{configurable:true,value:false});doc.dispatchEvent(new dom.window.Event('visibilitychange'));
    assert.equal([...timers.values()].filter(t=>t.ms===60000).length,1,'one timer on resume');
    controls.open();assert.equal(opened,1);assert.equal(controls.profile.name,'Jooj');
  }finally{globalThis.setTimeout=realSet;globalThis.clearTimeout=realClear;dom.window.close();}
});
