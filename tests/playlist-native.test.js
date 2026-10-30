import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import {setupPlaylists} from '../app/src/main/assets/www/playlist-ui.js';
import {coverSvg,validCoverTemplate,COVER_TEMPLATES,V2_COVER_TEMPLATES} from '../app/src/main/assets/www/android-covers.js';
import {cleanProfile} from '../app/src/main/assets/www/android-welcome.js';

const www=file=>readFileSync(new URL('../app/src/main/assets/www/'+file,import.meta.url),'utf8');
class Element{listeners=new Map();value='';hidden=false;disabled=false;innerHTML='';textContent='';open=false;checked=false;
  addEventListener(type,handler){if(!this.listeners.has(type))this.listeners.set(type,[]);this.listeners.get(type).push(handler);}
  showModal(){this.open=true;}close(){this.open=false;}focus(){}toggleAttribute(){}querySelectorAll(){return [];}}

function harness(){
  const elements=new Map();const $=id=>{if(!elements.has(id))elements.set(id,new Element());return elements.get(id);};
  globalThis.document={getElementById:$};
  const tracks=[{id:'a',title:'Asa branca',artist:'Luiz Gonzaga',duration:164,nativeSource:{uri:'content://a'}},{id:'b',title:'Xote',artist:'Trio',duration:171},{id:'ext-temporary',title:'Temporária',external:true},{id:'preview',title:'Prévia',preview:true}];
  const opened=[],replies=[],persisted=[],imported=[],selected=[],plays=[];
  const bridge={composePlaylistAvailable:()=>true,composePlaylistOpen:raw=>opened.push(JSON.parse(raw)),composePlaylistResult:raw=>replies.push(JSON.parse(raw))};
  const ui=setupPlaylists({getTracks:()=>tracks,getFilter:()=>'playlists',escape:String,icon:()=>'',notify(){},
    persist:async record=>{persisted.push(structuredClone(record));return true;},erase:async()=>{},onChange(){},onSelect:id=>selected.push(id),onPlay:ids=>plays.push(ids),onRemoveTrack(){},
    importEntries:async entries=>{imported.push(...entries);tracks.push({id:'c',title:'Feira de Mangaio',artist:'Clara Nunes',nativeSource:{uri:'content://c'}});return new Map([['content://a','a'],['content://c','c']]);},
    bridge:()=>bridge});
  const settle=()=>new Promise(resolve=>setTimeout(resolve,10));
  return {ui,$,opened,replies,persisted,imported,selected,plays,settle};
}

test('Nova playlist opens the native editor with the library, its file links and the theme',()=>{
  const h=harness();
  h.ui.openEditor(null,'b');
  assert.equal(h.opened.length,1);assert.equal(h.$('playlist-editor').open,false,'the WebView editor stays closed');
  const payload=h.opened[0];
  assert.equal(payload.editing,false);assert.deepEqual(payload.trackIds,['b']);
  assert.deepEqual(payload.tracks.map(t=>[t.id,t.uri]),[['a','content://a'],['b','']]);
  assert.ok(Array.isArray(payload.colors));
});

test('saving keeps the chosen order, adds folder files to the library and answers the native screen',async()=>{
  const h=harness();
  globalThis.__ondaPlaylistNative(JSON.stringify({type:'save',token:'t1',id:'',name:'  Domingo de forró ',cover:{kind:'template',id:'onda-destaque'},
    items:[{entry:{uri:'content://c',name:'Feira.mp3',location:{kind:'media'}}},{trackId:'b'},{trackId:'a'}]}));
  await h.settle();
  assert.equal(h.imported.length,1,'only the file that is not in the library is imported');
  const saved=h.persisted.at(-1);
  assert.equal(saved.name,'Domingo de forró');assert.deepEqual(saved.trackIds,['c','b','a']);assert.equal(saved.coverTemplate,'onda-destaque');
  assert.deepEqual(h.replies.at(-1),{token:'t1',ok:true,id:saved.id,count:3,message:''});
  globalThis.__ondaPlaylistNative(JSON.stringify({type:'play',id:saved.id}));
  assert.deepEqual(h.plays.at(-1),['c','b','a']);assert.equal(h.selected.at(-1),saved.id);
});

test('editing a playlist sends it to the native editor and deleting answers the screen',async()=>{
  const h=harness();
  h.ui.restore([{id:'p',name:'Pé de serra',trackIds:['b','a'],coverTemplate:'farol',createdAt:1,updatedAt:2}]);
  h.ui.openEditor('p');
  const payload=h.opened.at(-1);
  assert.equal(payload.editing,true);assert.equal(payload.name,'Pé de serra');assert.deepEqual(payload.trackIds,['b','a']);
  assert.match(payload.coverColors.bg,/^#[0-9a-f]{6}$/i);assert.equal(payload.coverColors.ink,'#ffffff','3-digit colors expanded for Android');
  globalThis.__ondaPlaylistNative(JSON.stringify({type:'delete',token:'t2',id:'p'}));await h.settle();
  assert.deepEqual(h.replies.at(-1),{token:'t2',ok:true,deleted:true});assert.equal(h.ui.records.length,0);
});

test('a save without any usable track is refused with a message',async()=>{
  const h=harness();
  globalThis.__ondaPlaylistNative(JSON.stringify({type:'save',token:'t3',name:'Vazia',items:[{trackId:42}]}));await h.settle();
  assert.equal(h.replies.at(-1).ok,false);assert.match(h.replies.at(-1).error,/Nenhuma/);assert.equal(h.persisted.length,0);
});

test('V2 covers: the logo wave on flat colors, valid for saved playlists, carousel unchanged',()=>{
  assert.equal(COVER_TEMPLATES.length,8);
  assert.deepEqual(V2_COVER_TEMPLATES.map(t=>t.id),['onda-destaque','onda-escura','onda-clara']);
  for(const t of V2_COVER_TEMPLATES){assert.equal(validCoverTemplate(t.id),true);const svg=coverSvg(t.id,'Domingo');assert.match(svg,/^<svg class="onda-cover"/);assert.match(svg,/>Domingo<\/text>/);assert.match(svg,/M3 13 C6 3/);}
});

test('welcome is optional: off by default, switch in Configurações, Início greeting follows it',()=>{
  assert.equal(cleanProfile({welcomed:false}).enabled,false);
  const html=www('index.html'),welcome=www('android-welcome.js'),home=www('android-compose-home.js');
  assert.match(html,/id="settings-welcome" type="checkbox" role="switch"/);assert.match(html,/id="settings-welcome-open"/);
  assert.match(welcome,/if\(profile\.welcomed\|\|!profile\.enabled\)return;/,'the reception never opens by itself when off');
  assert.match(welcome,/__ondaWelcomeState=\(\)=>\(\{enabled:profile\.enabled,name:profile\.name\}\)/);
  assert.match(home,/welcome:header\?\(win\.__ondaWelcomeState\?\.\(\)\|\|null\):null/);
  assert.match(home,/action==='search'\)doc\.getElementById\('home-search'\)/);
});

