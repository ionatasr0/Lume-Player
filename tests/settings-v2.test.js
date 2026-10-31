import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import {JSDOM} from 'jsdom';
import {setupComposeSettings,setupSettingsV2,cleanHotbar,applyHotbar,writeControl,readControl,WEB_DEFAULTS} from '../app/src/main/assets/www/android-compose-settings.js';

const html=readFileSync(new URL('../app/src/main/assets/www/index.html',import.meta.url),'utf8');

test('Configurações 2.0 keeps every older WebView control as the storage of its preference',()=>{
  for(const id of ['settings-theme','settings-cover-style','settings-background','settings-animations','settings-launch','settings-cascade','settings-swipe','settings-normalize','settings-name','settings-welcome','settings-auto-add','settings-library-scope','library-engine-automatic','library-engine-recursive'])
    assert.match(html,new RegExp(`id="${id}"`),id);
  assert.deepEqual(Object.keys(WEB_DEFAULTS).sort(),['animations','autoAdd','background','cascade','coverStyle','launch','libAuto','normalize','recursive','scope','swipe','theme','welcome']);
  assert.ok(!('name' in WEB_DEFAULTS),'a reset keeps the person\'s name');
});

test('writing a control fires the same change event a tap would, and rejects unknown options',()=>{
  const dom=new JSDOM('<select id="settings-theme"><option value="dark">E</option><option value="light">B</option></select><input id="settings-swipe" type="checkbox" checked><input id="settings-name" type="text">');
  const doc=dom.window.document,events=[];doc.addEventListener('change',e=>events.push(e.target.id));doc.addEventListener('input',e=>events.push('input:'+e.target.id));
  assert.equal(writeControl(doc,'theme','light'),true);assert.equal(readControl(doc,'theme'),'light');
  assert.equal(writeControl(doc,'theme','neon'),false);assert.equal(readControl(doc,'theme'),'light');
  assert.equal(writeControl(doc,'swipe',false),true);assert.equal(readControl(doc,'swipe'),false);
  assert.equal(writeControl(doc,'swipe',false),true,'no event when nothing changes');
  writeControl(doc,'name','Jooj');
  assert.deepEqual(events,['settings-theme','settings-swipe','input:settings-name','settings-name']);
});

test('hotbar: settings always stays last, at most five, shortcuts created once and reordered',()=>{
  assert.deepEqual(cleanHotbar(['settings','labs','labs','x','home']),['labs','home','settings']);
  assert.equal(cleanHotbar(['sua','home','pastas','files','player','labs']).length,5);
  const dom=new JSDOM('<nav id="onda-navigation"><button id="nav-sua-onda"></button><button id="section-home"></button><button id="section-files"></button><button id="section-settings"></button></nav>');
  const doc=dom.window.document,opened=[];
  applyHotbar(doc,['labs','home','player'],{labs:()=>opened.push('labs')});
  applyHotbar(doc,['labs','home','player'],{});
  const visible=[...doc.querySelectorAll('#onda-navigation>button')].filter(b=>!b.hidden).map(b=>b.id);
  assert.deepEqual(visible,['nav-shortcut-labs','section-home','nav-shortcut-player','section-settings']);
  assert.equal(doc.querySelectorAll('#nav-shortcut-labs').length,1);
  assert.equal(doc.getElementById('nav-sua-onda').hidden,true);
  doc.getElementById('nav-shortcut-labs').click();assert.deepEqual(opened,['labs']);
});

test('settings v2 applies Home style and the Sua Onda card; the miniplayer option is gone',()=>{
  const dom=new JSDOM('<body><nav id="onda-navigation"><button id="nav-sua-onda"></button><button id="section-home"></button><button id="section-files"></button><button id="section-settings"></button></nav><input id="settings-bar" type="checkbox" checked></body>');
  const win=dom.window,doc=win.document;let stored={homeStyle:'pastas',hotbar:['sua','home','files','settings'],suaOndaHome:true};
  const bridge={settingsV2:()=>JSON.stringify(stored)};
  setupSettingsV2({doc,win,bridge});
  assert.equal(doc.body.dataset.homeStyle,'pastas');assert.equal(doc.body.classList.contains('sua-onda-home'),false);
  win.__ondaSettingsChanged({homeStyle:'resumido',hotbar:['home','player','settings'],suaOndaHome:true});
  assert.equal(doc.body.dataset.homeStyle,'resumido');assert.equal(doc.body.classList.contains('sua-onda-home'),true);
  assert.equal(doc.getElementById('settings-bar').checked,true,'Resumido no longer rewrites the old miniplayer preference');
  win.__ondaSettingsChanged({homeStyle:'classico',hotbar:['home','settings'],suaOndaHome:false});
  assert.equal(doc.body.classList.contains('sua-onda-home'),false);
  dom.window.close();
});

test('native settings take the settings tab only, step aside for dialogs and read the library status',async()=>{
  const dom=new JSDOM('<body data-section="settings"><header class="app-shell"></header><section id="settings-screen"><select id="settings-theme"><option value="dark">E</option><option value="light">B</option></select><input id="settings-normalize" type="checkbox" checked></section><nav id="onda-navigation"></nav><dialog id="d"></dialog><button id="vault-manage"></button><button id="evil"></button></body>',{pretendToBeVisual:true});
  const win=dom.window,doc=win.document,calls=[],frames=[];win.requestAnimationFrame=f=>{frames.push(f);return frames.length;};win.cancelAnimationFrame=()=>{};win.matchMedia=()=>({matches:false});
  const oldObserver=globalThis.MutationObserver;globalThis.MutationObserver=win.MutationObserver;
  Object.defineProperty(win,'innerHeight',{value:844,configurable:true});Object.defineProperty(win,'innerWidth',{value:390,configurable:true});
  doc.getElementById('onda-navigation').getBoundingClientRect=()=>({left:12,top:760,width:366,height:68});
  win.__ondaLibraryEngine={status:{folders:[{uri:'content://tree/1',name:'Música',count:12}]},busy:false,message:()=>''};
  const bridge={composeSettingsAvailable:()=>true,composeSettingsUpdate:raw=>calls.push(JSON.parse(raw))};
  const flush=async()=>{await new Promise(setImmediate);for(let i=0;i<4;i++)for(const f of frames.splice(0))f();};
  let adapter;
  try{
    adapter=setupComposeSettings({doc,win,bridge});await flush();
    let v=calls.at(-1);assert.equal(v.active,true);assert.equal(v.entered,true);assert.equal(v.values.theme,'dark');assert.equal(v.values.normalize,true);
    assert.equal(v.rect.y+v.rect.height,760);assert.equal(v.library.folders[0].detail,'12 músicas');
    assert.equal(doc.getElementById('settings-screen').style.visibility,'hidden');
    win.__ondaSettingsNative.set('theme','light');await flush();assert.equal(doc.getElementById('settings-theme').value,'light');
    let clicked=[];doc.getElementById('vault-manage').onclick=()=>clicked.push('vault');doc.getElementById('evil').onclick=()=>clicked.push('evil');
    win.__ondaSettingsNative.click('vault-manage');win.__ondaSettingsNative.click('evil');assert.deepEqual(clicked,['vault']);
    doc.getElementById('d').setAttribute('open','');await flush();assert.equal(calls.at(-1).active,false);assert.equal(doc.getElementById('settings-screen').style.visibility,'');
    doc.getElementById('d').removeAttribute('open');await flush();assert.equal(calls.at(-1).active,true);assert.equal(calls.at(-1).entered,false,'a dialog keeps the current page');
    doc.body.dataset.section='home';await flush();assert.equal(calls.at(-1).active,false);
  }finally{adapter?.destroy();globalThis.MutationObserver=oldObserver;}
});

test('the APK side wires settings, icons, widgets and service hooks without touching Media3 setup',()=>{
  const read=p=>readFileSync(new URL('../app/src/main/'+p,import.meta.url),'utf8');
  const manifest=read('AndroidManifest.xml');
  for(const alias of ['LauncherOriginal','LauncherSmile','LauncherFlow'])assert.match(manifest,new RegExp(`activity-alias android:name="\\.${alias}"`));
  assert.equal((manifest.match(/android\.intent\.category\.LAUNCHER/g)||[]).length,3);
  assert.match(manifest,/\.LauncherOriginal"[^>]*android:enabled="true"/);assert.match(manifest,/\.LauncherSmile"[^>]*android:enabled="false"/);
  const main=read('java/com/interbus/ondaplayer/MainActivity.java');
  assert.match(main,/composeSettings\.back\(\)/);assert.match(main,/RESUME_LAST/);assert.match(main,/KEEP_LOCKED/);
  const service=read('kotlin/com/interbus/ondaplayer/PlaybackService.kt');
  assert.match(service,/override fun onTaskRemoved/);assert.match(service,/PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY/);assert.match(service,/"holdSpeed"/);
  assert.match(read('assets/www/android-native-chrome.js'),/homeStyle!=='resumido'/,'Resumido has no native miniplayer');
  const app=read('assets/www/app.js');assert.match(app,/setupComposeSettings\(\)/);assert.match(app,/__ondaWidgetShelfOpen/);
});

test('Onda Resumido: fixed hotbar with only the cover of what plays (it opens the player) and Labs, saved shortcuts untouched',async()=>{
  const {setupSettingsV2,RESUMIDO_HOTBAR}=await import('../app/src/main/assets/www/android-compose-settings.js');
  const dom=new JSDOM('<body><nav id="onda-navigation"><button id="nav-sua-onda"></button><button id="section-home"></button><button id="section-files"></button><button id="section-settings"></button></nav></body>');
  const win=dom.window,doc=win.document,calls=[];
  let now={current:{id:'t1',title:'This Song',artist:'Conan Gray',artwork:'art.jpg',playing:true},progress:.5};
  win.__ondaResumidoData=()=>now;
  const stored={homeStyle:'resumido',hotbar:['sua','home','files','settings']};
  const v2=setupSettingsV2({doc,win,bridge:{settingsV2:()=>JSON.stringify(stored)},actions:{player:()=>calls.push('player'),labs:()=>calls.push('labs')}});
  try{
    assert.deepEqual(RESUMIDO_HOTBAR,['home','files','player','labs','settings']);
    const visible=[...doc.getElementById('onda-navigation').children].filter(e=>!e.hidden).map(e=>e.id);
    assert.deepEqual(visible,['section-home','section-files','nav-player-cover','nav-shortcut-labs','section-settings']);
    const cover=doc.getElementById('nav-player-cover');
    assert.equal(cover.getAttribute('aria-label'),'Abrir o player: This Song, Conan Gray');assert.equal(cover.querySelector('img').getAttribute('src'),'art.jpg');
    assert.equal(cover.querySelectorAll('button').length,0,'no play button or title: only the cover');
    cover.click();doc.getElementById('nav-shortcut-labs').click();
    assert.deepEqual(calls,['player','labs']);
    assert.equal(doc.getElementById('nav-sua-onda').hidden,true);
    win.__ondaSettingsChanged({homeStyle:'pastas',hotbar:['sua','home','files','settings']});
    assert.equal(doc.getElementById('nav-player-cover').hidden,true);assert.equal(doc.getElementById('nav-sua-onda').hidden,false);
    assert.equal(stored.hotbar.join(),'sua,home,files,settings','the saved shortcuts are untouched');
  }finally{v2.destroy();dom.window.close();}
});

test('Compose hotbar: describes the WebView bar (geometry and buttons), hides under dialogs, taps click the same button',async()=>{
  const {setupComposeHotbar,hotbarItems}=await import('../app/src/main/assets/www/android-compose-hotbar.js');
  const dom=new JSDOM('<body data-section="home"><nav id="onda-navigation"><button id="section-home" class="nav-tab active" aria-label="Início"></button><button id="section-files" class="nav-tab" aria-label="Biblioteca"></button><button id="nav-shortcut-labs" hidden aria-label="Labs"></button><button id="nav-player-cover" aria-label="Abrir o player"></button></nav><dialog id="d"></dialog></body>',{pretendToBeVisual:true});
  const win=dom.window,doc=win.document,calls=[],frames=[];win.requestAnimationFrame=f=>{frames.push(f);return frames.length;};win.cancelAnimationFrame=()=>{};win.matchMedia=()=>({matches:false});
  const nav=doc.getElementById('onda-navigation');nav.getBoundingClientRect=()=>({left:12,top:760,width:366,height:68});
  const flush=async()=>{await new Promise(setImmediate);for(let i=0;i<3;i++)for(const f of frames.splice(0))f();};
  const bridge={composeHotbarAvailable:()=>true,composeHotbarUpdate:raw=>calls.push(JSON.parse(raw))};
  const adapter=setupComposeHotbar({doc,win,bridge});
  try{
    await flush();
    const v=calls.at(-1);assert.equal(v.active,true);assert.deepEqual(v.rect,{x:12,y:760,width:366,height:68});assert.equal(v.vertical,false);
    assert.deepEqual(v.items.map(i=>i.id),['section-home','section-files','nav-player-cover']);assert.equal(v.items[0].active,true);
    assert.ok(doc.body.classList.contains('native-hotbar'),'the WebView bar is kept for geometry but not drawn');
    let clicked=0;doc.getElementById('section-files').addEventListener('click',()=>clicked++);
    win.__ondaHotbarTap('section-files');win.__ondaHotbarTap('d');assert.equal(clicked,1);
    doc.getElementById('d').setAttribute('open','');await flush();assert.equal(calls.at(-1).active,false);
    assert.deepEqual(hotbarItems(nav,win).map(i=>i.label),['Início','Biblioteca','Abrir o player']);
  }finally{adapter.destroy();dom.window.close();}
});
