// Discovery + Butter 2X — battery guards: no WebView timer keeps ticking off screen, and the WebView learns it is hidden.
import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import {JSDOM} from 'jsdom';
import {setupComposeSettings} from '../app/src/main/assets/www/android-compose-settings.js';

test('the Settings library poll exists only while Settings is on screen and visible',async()=>{
  const dom=new JSDOM('<body data-section="home"><header class="app-shell"></header><section id="settings-screen"></section><nav id="onda-navigation"></nav></body>',{pretendToBeVisual:true});
  const win=dom.window,doc=win.document,frames=[];
  win.requestAnimationFrame=f=>{frames.push(f);return frames.length;};win.cancelAnimationFrame=()=>{};win.matchMedia=()=>({matches:false});
  const live=new Set();let next=1;
  win.setInterval=()=>{const id=next++;live.add(id);return id;};win.clearInterval=id=>{live.delete(id);};
  let hidden=false;Object.defineProperty(doc,'hidden',{get:()=>hidden,configurable:true});
  const oldObserver=globalThis.MutationObserver;globalThis.MutationObserver=win.MutationObserver;
  const flush=async()=>{await new Promise(setImmediate);for(let i=0;i<3;i++)for(const f of frames.splice(0))f();};
  let adapter;
  try{
    adapter=setupComposeSettings({doc,win,bridge:{composeSettingsAvailable:()=>true,composeSettingsUpdate:()=>{}}});await flush();
    assert.equal(live.size,0,'no poll outside Settings (it used to tick every 700 ms forever)');
    doc.body.dataset.section='settings';await flush();assert.equal(live.size,1,'poll while Settings is shown');
    hidden=true;doc.dispatchEvent(new win.Event('visibilitychange'));await flush();assert.equal(live.size,0,'app hidden: poll stops');
    hidden=false;doc.dispatchEvent(new win.Event('visibilitychange'));await flush();assert.equal(live.size,1,'back on Settings: poll again');
    doc.body.dataset.section='files';await flush();assert.equal(live.size,0,'left Settings: poll stops');
    doc.body.dataset.section='settings';await flush();adapter.destroy();adapter=null;assert.equal(live.size,0,'destroy clears it');
  }finally{adapter?.destroy();globalThis.MutationObserver=oldObserver;dom.window.close();}
});

test('MainActivity tells the WebView it is hidden when stopped, but not for the translucent player or PiP',()=>{
  const main=readFileSync(new URL('../app/src/main/java/com/interbus/ondaplayer/MainActivity.java',import.meta.url),'utf8');
  assert.match(main,/protected void onStart\(\)\{super\.onStart\(\);if\(web!=null\)web\.onResume\(\);\}/);
  assert.match(main,/protected void onStop\(\)\{\s*super\.onStop\(\);\s*if\(web!=null&&!isChangingConfigurations\(\)&&!isInPictureInPictureMode\(\)\)web\.onPause\(\);/);
  assert.doesNotMatch(main,/protected void onPause\(\)\{[^}]*web\.onPause\(\)/,'onPause would also fire under the translucent player');
});
