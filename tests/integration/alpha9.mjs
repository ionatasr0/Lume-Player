import {JSDOM} from 'jsdom';
import {indexedDB,IDBObjectStore} from 'fake-indexeddb';
import {readFile} from 'node:fs/promises';
import {pathToFileURL,fileURLToPath} from 'node:url';
import assert from 'node:assert/strict';
const root=process.argv.slice(2).find(arg=>arg.startsWith('/workspace/'))||fileURLToPath(new URL('../../app/src/main/assets/www',import.meta.url));
const native=process.argv.includes('--native'),commands=[],animations=[];
let clock=1000,frameId=0,frames=new Map(),scroll=0,loads=0,plays=0,pauses=0;
const wait=()=>new Promise(resolve=>setTimeout(resolve,15));
const initialSettings={favorites:['a'],currentId:'a',queue:['a','b','c'],baseQueue:['a','b','c'],volume:.42,repeat:'off',animations:true,glass:true,theme:'light',futurePreference:'preserved'};
function environment(settings){
  const dom=new JSDOM(html,{url:'https://onda-jooj-player.breezyhill16.chatgpt.site/',pretendToBeVisual:true});
  const w=dom.window,mediaState=new WeakMap();
  const state=el=>{if(!mediaState.has(el))mediaState.set(el,{paused:true,ended:false,time:0,duration:120});return mediaState.get(el);};
  for(const [name,field]of[['paused','paused'],['ended','ended'],['currentTime','time'],['duration','duration']])Object.defineProperty(w.HTMLMediaElement.prototype,name,{configurable:true,get(){return state(this)[field];},set(value){state(this)[field]=value;}});
  w.HTMLMediaElement.prototype.load=function(){if(this.id==='audio')loads++;state(this).time=0;};
  w.HTMLMediaElement.prototype.play=function(){plays++;state(this).paused=false;this.dispatchEvent(new w.Event('play'));return Promise.resolve();};
  w.HTMLMediaElement.prototype.pause=function(){pauses++;state(this).paused=true;this.dispatchEvent(new w.Event('pause'));};
  w.HTMLMediaElement.prototype.canPlayType=()=> 'probably'; const originalSrc=Object.getOwnPropertyDescriptor(w.HTMLMediaElement.prototype,'src'); Object.defineProperty(w.HTMLMediaElement.prototype,'src',{configurable:true,get(){return originalSrc.get.call(this);},set(value){originalSrc.set.call(this,value);if(!this.isConnected)queueMicrotask(()=>this.onloadedmetadata?.());}});
  w.HTMLDialogElement.prototype.showModal=function(){this.setAttribute('open','');};
  w.HTMLDialogElement.prototype.close=function(){this.removeAttribute('open');this.dispatchEvent(new w.Event('close'));};
  w.HTMLElement.prototype.scrollTo=function(options){this.scrollLeft=options.left||0;this.scrollTop=options.top||0;this.dispatchEvent(new w.Event('scroll'));};
  Object.defineProperty(w.HTMLElement.prototype,'clientWidth',{configurable:true,get(){return this.id==='expanded-pages'?390:350;}});w.HTMLElement.prototype.scrollIntoView=function(){};
  w.HTMLElement.prototype.animate=function(keyframes,options){animations.push({element:this,keyframes,options});return{finished:Promise.resolve(),cancel(){}};};
  w.HTMLElement.prototype.getBoundingClientRect=function(){
    let top=100,height=80,width=350,left=0;
    if(this.id==='expanded-player'){top=0;height=700;width=390;}
    if(this.matches('[data-queue-item]')){const list=[...this.parentElement.querySelectorAll('[data-queue-item]')];top=200+list.indexOf(this)*70;height=70;const dy=/translateY\(([-\d.]+)px\)/.exec(this.style.transform);if(dy)top+=Number(dy[1]);}
    if(this.classList.contains('editable-queue')){top=200;height=this.querySelectorAll('[data-queue-item]').length*70;}
    return{top,left,width,height,bottom:top+height,right:left+width,x:left,y:top,toJSON(){return this;}};
  };
  w.matchMedia=()=>({matches:false,addEventListener(){},removeEventListener(){}});w.scrollTo=options=>{scroll=options.top||0;};Object.defineProperty(w,'scrollY',{get:()=>scroll});
  for(const name of ['window','document','location','localStorage','HTMLElement','Element','Image','Event','CustomEvent','KeyboardEvent','EventTarget','MutationObserver','getComputedStyle'])Object.defineProperty(globalThis,name,{value:w[name],configurable:true,writable:true});
  Object.defineProperty(globalThis,'navigator',{value:w.navigator,configurable:true});Object.defineProperty(globalThis,'performance',{value:{now:()=>clock},configurable:true});
  globalThis.matchMedia=w.matchMedia;globalThis.indexedDB=indexedDB;w.indexedDB=indexedDB;
  globalThis.requestAnimationFrame=cb=>{frames.set(++frameId,cb);return frameId;};globalThis.cancelAnimationFrame=id=>frames.delete(id);
  localStorage.setItem('onda:settings',JSON.stringify(settings));
  if(native)globalThis.OndaAndroid={hasTrack:()=>true,snapshot:()=> '{}',command:json=>commands.push(JSON.parse(json)),version:()=> 'test',removeTrack:()=>{}};
  return dom;
}
const html=await readFile(root+'/index.html','utf8');
const open=()=>new Promise((resolve,reject)=>{const r=indexedDB.open('onda-music',2);r.onupgradeneeded=()=>{r.result.createObjectStore('tracks',{keyPath:'id'});r.result.createObjectStore('playlists',{keyPath:'id'});};r.onsuccess=()=>resolve(r.result);r.onerror=reject;});
const db=await open(),tx=db.transaction(['tracks','playlists'],'readwrite');
const file=new Blob(['unchanged-song-bytes'],{type:'audio/mpeg'});
const records=[{id:'a',title:'Minha faixa',artist:'Banda ONDA',album:'Águas claras',trackNumber:2},{id:'b',title:'Convidado',artist:'Jooj / Banda ONDA',album:'águas claras',albumArtist:'Banda ONDA',trackNumber:1},{id:'c',title:'Sem álbum',artist:'Banda ONDA',album:'Seus arquivos'}].map(record=>({...record,file:new Blob(['song-'+record.id],{type:'audio/mpeg'}),metadataEditedAt:123,fileName:record.id+'.mp3',kind:'audio',format:'MP3',duration:120,demo:false,color:1}));
for(const record of records)tx.objectStore('tracks').put(record);
tx.objectStore('playlists').put({id:'playlist-1',name:'Meus favoritos',trackIds:['c','a','b'],createdAt:1,updatedAt:1,cover:null});
await new Promise(resolve=>tx.oncomplete=resolve);db.close();
let dom=environment(initialSettings);
const {hashBlob}=await import(pathToFileURL(root+'/content-hash.js').href);
const hashA=await hashBlob(new Blob(['song-a'])),hashNew=await hashBlob(new Blob(['new-song']));
const nativeRef=(id,title,hash,kind='audio')=>({id,token:'token-'+id,fileName:title+(kind==='video'?'.mp4':'.flac'),title,artist:'Artista do arquivo',album:'Álbum do arquivo',duration:120,fileSize:kind==='video'?12345678:123456789,kind,mime:kind==='video'?'video/mp4':'audio/flac',path:title+(kind==='video'?'.mp4':'.flac'),contentHash:hash,nativeSource:{provider:'document',uri:'content://local/document/'+id}});
const sourceA={...nativeRef('original-a','Título original',hashA),fileSize:6},newSong=nativeRef('new-song','Faixa nova',hashNew),video=nativeRef('new-video','Meu vídeo','sha256:'+('b'.repeat(64)),'video');
let legacyPrivate=new Set(['a','b','c']),registered=new Map(),available=true,pickerCalls=0,cleanup=[],activeLegacy='a',snapshot={};
const bridge=globalThis.OndaAndroid;
bridge.hasTrack=id=>available&&registered.has(id)||legacyPrivate.has(id);
bridge.snapshot=()=>JSON.stringify(snapshot);bridge.storageReport=()=>JSON.stringify({legacyIds:[...legacyPrivate],legacyBytes:legacyPrivate.size*6});
bridge.commitLinkedTrack=id=>{const linked=registered.get(id);if(!linked?.legacyLink)return false;cleanup.push(id);if(activeLegacy!==id)legacyPrivate.delete(id);return true;};
bridge.command=json=>{const data=JSON.parse(json);commands.push(data);if(['play','video'].includes(data.action)&&activeLegacy&&activeLegacy!==data.track.id){legacyPrivate.delete(activeLegacy);activeLegacy='';}};
let chosen=[newSong];
const deliver=(requestId,items)=>queueMicrotask(()=>{globalThis.__ondaMusicDiscovery({requestId,type:'batch',items});globalThis.__ondaMusicDiscovery({requestId,type:'done'});});
bridge.pickMusicFiles=(id,flac,videos)=>{pickerCalls++;assert.equal(flac,false);assert.equal(videos,false,'0.12: o seletor pede somente áudio');deliver(id,chosen);};
bridge.scanMusic=id=>deliver(id,[sourceA,newSong]);bridge.scanMusicFolder=bridge.scanMusic;bridge.cancelMusicScan=()=>{};
bridge.resolveMusic=(id,json)=>{
 const rows=[];for(const token of JSON.parse(json)){
  const key=typeof token==='string'?token:token.token,item=[sourceA,newSong,video].find(t=>t.token===key);assert.ok(item);
  let record={...item};if(typeof token==='object'){assert.equal(token.id,'a');assert.equal(token.expectedHash,hashA);record={...record,id:token.id,legacyLink:true};}
  registered.set(record.id,record);rows.push(record);
 }deliver(id,rows);
};
const composeCheck=process.argv.includes('--compose-player'),nativeLaunches=[];
if(composeCheck){
 bridge.composePlayerAvailable=()=>true;
 bridge.openComposePlayer=(...args)=>{nativeLaunches.push(args);return true;};
 localStorage.setItem('onda:compose-player','0');
}
await import(pathToFileURL(root+'/app.js').href+'?alpha9-first');document.getElementById('launch-enter')?.click();await wait();await wait();
const $=id=>document.getElementById(id),click=id=>{clock+=500;$(id).click();},settings=()=>JSON.parse(localStorage.getItem('onda:settings'));
const readStore=async(name='tracks')=>{const database=await open(),tx=database.transaction(name,'readonly'),r=tx.objectStore(name).getAll();const result=await new Promise(resolve=>r.onsuccess=()=>resolve(r.result));database.close();return result;};
const until=async predicate=>{for(let i=0;i<100&&!predicate();i++)await wait();assert.ok(predicate());};
click('play');await wait();globalThis.__ondaNativeState({id:'a',playing:true,position:41.2,duration:120,volume:.42,muted:false});
if(composeCheck){
 const previousCommands=JSON.stringify(commands);
 assert.equal($('settings-compose-player'),null,'no activation switch');
 bridge.consumeOpenPlayer=()=>true;await globalThis.__ondaOpenPlayer();await wait();
 assert.equal(nativeLaunches.length,1,'native player opens even with the old preference disabled');
 assert.equal($('expanded-player').classList.contains('is-expanded'),false);
 assert.equal(JSON.stringify(commands),previousCommands,'opening presentation cannot issue transport commands');
 globalThis.__ondaComposePlayerFailed();await wait();
 assert.equal($('expanded-player').classList.contains('is-expanded'),false,'failure callback cannot open old player');
 bridge.openComposePlayer=()=>false;
 bridge.consumeOpenPlayer=()=>true;await globalThis.__ondaOpenPlayer();await wait();
 assert.equal($('expanded-player').classList.contains('is-expanded'),false,'rejected launch cannot open old player');
 bridge.openComposePlayer=()=>{throw Error('launch failed');};
 bridge.consumeOpenPlayer=()=>true;await globalThis.__ondaOpenPlayer();await wait();
 assert.equal($('expanded-player').classList.contains('is-expanded'),false,'exception cannot open old player');
 console.log('Compose player JSDOM passed: automatic native entry, no switch, no old-player fallback on callback/rejection/exception, no transport side effects.');
 dom.window.close();process.exit(0);
}

const transport=()=>({loads,plays,pauses,commands:commands.filter(c=>['play','pause','seek'].includes(c.action)).length}),before=transport();
const untouched=()=>{assert.deepEqual(transport(),before);assert.ok(Math.abs(Number($('seek').value)*120/100-41.2)<.001);assert.deepEqual(settings().favorites,['a']);};
// Every normal add button opens the native picker; no WebView File/Blob is created.
document.querySelector('[data-import]').click();await until(()=>$('discovery-review').hidden===false);
assert.equal(pickerCalls,1);assert.equal((await readStore()).length,3);assert.equal($('discovery-flac').checked,false);untouched();
click('discovery-confirm');await until(()=>!$('music-discovery-dialog').open);
let rows=await readStore();assert.equal(rows.length,4);let added=rows.find(t=>t.id===newSong.id);assert.equal(added.file,undefined);assert.equal(added.storageVersion,3);assert.equal(added.nativeSource.provider,'document');assert.ok(JSON.stringify(added).length<2000);untouched();
assert.deepEqual(settings().queue,['a','b','c','new-song']);
// Scan the original of an edited legacy song. Review retains all existing data.
click('section-settings');click('android-link-originals');click('discovery-native');await until(()=>$('discovery-review').hidden===false);
assert.equal($('discovery-results').querySelectorAll('input').length,1);assert.ok($('discovery-results').textContent.includes('Vincular original'));assert.ok($('discovery-confirm').textContent.includes('Vincular'));
rows=await readStore();assert.equal(await rows.find(t=>t.id==='a').file.text(),'song-a');assert.equal(rows.find(t=>t.id==='a').contentHash,undefined);assert.deepEqual(cleanup,[]);untouched();
// A failed transaction cannot delete the old Blob or its private native copy.
const put=IDBObjectStore.prototype.put;IDBObjectStore.prototype.put=function(record){if(record.id==='a'&&record.storageVersion===3)throw Error('simulated full disk');return put.call(this,record);};
click('discovery-confirm');await until(()=>!$('music-discovery-dialog').open);IDBObjectStore.prototype.put=put;
rows=await readStore();assert.equal(await rows.find(t=>t.id==='a').file.text(),'song-a');assert.deepEqual(cleanup,[]);assert.ok(legacyPrivate.has('a'));untouched();
// Retry preserves the old ID and edits, commits without audio bytes, then requests cleanup.
click('android-link-originals');click('discovery-native');await until(()=>$('discovery-review').hidden===false);click('discovery-confirm');await until(()=>!$('music-discovery-dialog').open);
rows=await readStore();const linked=rows.find(t=>t.id==='a');assert.equal(linked.file,undefined);assert.equal(linked.title,'Minha faixa');assert.equal(linked.album,'Águas claras');assert.equal(linked.metadataEditedAt,123);assert.equal(linked.storageVersion,3);assert.equal(linked.nativeSource.uri,sourceA.nativeSource.uri);assert.deepEqual(cleanup,['a']);assert.ok(legacyPrivate.has('a'),'active legacy file is retained until release');
assert.equal(await rows.find(t=>t.id==='b').file.text(),'song-b');assert.equal(await rows.find(t=>t.id==='c').file.text(),'song-c');assert.deepEqual(settings().queue,['a','b','c','new-song']);untouched();
let playlists=await readStore('playlists');assert.deepEqual(playlists[0].trackIds,['c','a','b']);
// An unavailable original reports access trouble, never importing a replacement Blob.
available=false;click('section-files');click('tab-imports');document.querySelector('[data-track="new-song"]').querySelector('[data-track-action=play]').click();await wait();
assert.ok($('toast').textContent.includes('original'));assert.equal((await readStore()).find(t=>t.id==='new-song').file,undefined);available=true;
// 0.12: vídeo foi removido. Uma seleção de vídeo é ignorada e nada é salvo.
chosen=[video];document.querySelector('[data-import]').click();await until(()=>$('music-discovery-dialog').open&&$('discovery-status').textContent.includes('ignoradas')&&$('discovery-review').hidden);
rows=await readStore();assert.equal(rows.find(t=>t.id==='new-video'),undefined,'vídeo não é salvo');$('music-discovery-dialog').close();await wait();
click('tab-imports');document.querySelector('[data-track="new-song"]').querySelector('[data-track-action=play]').click();await wait();
assert.ok(!legacyPrivate.has('a'),'changing source releases the old private audio copy');
// Restart restores linked and unmatched legacy entries without recreating copies or changing IDs.
const saved=settings();dom.window.close();frames.clear();dom=environment(saved);
Object.assign(globalThis.OndaAndroid,{hasTrack:bridge.hasTrack,snapshot:()=> '{}',storageReport:bridge.storageReport,commitLinkedTrack:bridge.commitLinkedTrack});
await import(pathToFileURL(root+'/app.js').href+'?alpha9-reload');document.getElementById('launch-enter')?.click();await wait();await wait();
rows=await readStore();assert.equal(rows.length,4);assert.equal(rows.find(t=>t.id==='a').file,undefined);assert.equal(await rows.find(t=>t.id==='b').file.text(),'song-b');assert.deepEqual(settings().favorites,['a']);assert.equal(settings().futurePreference,'preserved');assert.deepEqual((await readStore('playlists'))[0].trackIds,['c','a','b']);
console.log('Alpha 9 integration passed: native manual add without Blobs, original-verified legacy linking, failed save protection, deferred cleanup, stable playback/IDs/edits/queue/playlists/favorites, unavailable originals, video streaming and restart.');dom.window.close();process.exit(0);
