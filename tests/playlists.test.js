import test from 'node:test';
import assert from 'node:assert/strict';
import {cleanPlaylist,selectPlaylistTracks,editPlaylistTracks,preparePlaylistCover} from '../app/src/main/assets/www/playlists.js';
import {setupPlaylists} from '../app/src/main/assets/www/playlist-ui.js';

const tracks=[{id:'a',title:'Asa branca',artist:'Luiz',album:'Forró'},{id:'b',title:'Xote do sertão',artist:'Trio',album:'Pé de serra'},{id:'c',title:'Órbita',artist:'ONDA',demo:true}];
const record=(extra={})=>({id:'p',name:'Pé de serra',trackIds:['b','a'],createdAt:1,updatedAt:2,...extra});
const escape=value=>String(value).replace(/[&<>"']/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));

class Element {
  listeners=new Map();attrs=new Map();value='';hidden=false;disabled=false;innerHTML='';textContent='';open=false;
  addEventListener(type,handler){if(!this.listeners.has(type))this.listeners.set(type,[]);this.listeners.get(type).push(handler);}
  async fire(type,event={}){for(const handler of this.listeners.get(type)||[])await handler({preventDefault(){},target:this,...event});}
  showModal(){this.open=true;}
  close(){this.open=false;this.fire('close');}
  focus(){}
  toggleAttribute(name,value){if(value)this.attrs.set(name,'');else this.attrs.delete(name);}
  querySelectorAll(){return [];}
}
function harness({fail=false,sessionOnly=false}={}) {
  const elements=new Map();const $=id=>{if(!elements.has(id))elements.set(id,new Element());return elements.get(id);};
  globalThis.document={getElementById:$};
  const persisted=new Map(),notices=[],plays=[],removed=[];
  let selected=null,filter='playlists',broken=fail;
  let ui;
  ui=setupPlaylists({getTracks:()=>tracks,getFilter:()=>filter,escape,icon:name=>`<svg data-icon="${name}"></svg>`,notify:message=>notices.push(message),
    persist:async value=>{if(broken)throw new Error('quota');if(!sessionOnly)persisted.set(value.id,structuredClone(value));return !sessionOnly;},
    erase:async id=>{if(broken)throw new Error('quota');persisted.delete(id);},onChange(){},onSelect:id=>{selected=id;ui.select(id);},onPlay:ids=>plays.push(ids),onRemoveTrack:id=>removed.push(id)});
  const click=async(id,dataset=null)=>$(id).fire('click',dataset ? {target:{closest:()=>({dataset})}} : {});
  return {ui,$,persisted,notices,plays,removed,click,get selected(){return selected;},set broken(value){broken=value;},set filter(value){filter=value;}};
}

test('playlist recovery validates records, deduplicates IDs and removes unavailable files',()=>{
  assert.equal(cleanPlaylist(null),null);assert.equal(cleanPlaylist({id:'x',name:'  '}),null);
  const cover=new Blob(['image'],{type:'image/jpeg'});
  const actual=cleanPlaylist(record({name:'  Meu forró  ',trackIds:['b','b','missing','a',null],cover}),new Set(['a','b']));
  assert.equal(actual.name,'Meu forró');assert.deepEqual(actual.trackIds,['b','a']);assert.equal(actual.cover,cover);
  assert.equal(cleanPlaylist(record({cover:'blob:expired'})).cover,null);
});

test('playlist order composes with accent-insensitive search without changing the library',()=>{
  const before=structuredClone(tracks);
  assert.deepEqual(selectPlaylistTracks(record(),tracks).map(track=>track.id),['b','a']);
  assert.deepEqual(selectPlaylistTracks(record(),tracks,'pe de serra').map(track=>track.id),['b']);
  assert.deepEqual(selectPlaylistTracks(record(),tracks,'BRANCA').map(track=>track.id),['a']);
  assert.deepEqual(selectPlaylistTracks(record({trackIds:['lost']}),tracks),[]);
  assert.deepEqual(tracks,before);
});

test('adding, removing and moving tracks preserves unique selection and respects the boundaries',()=>{
  const ids=['b','a'];
  assert.deepEqual(editPlaylistTracks(ids,'b','add'),ids);
  assert.deepEqual(editPlaylistTracks(ids,'c','add'),['b','a','c']);
  assert.deepEqual(editPlaylistTracks(ids,'a','up'),['a','b']);
  assert.deepEqual(editPlaylistTracks(ids,'b','down'),['a','b']);
  assert.deepEqual(editPlaylistTracks(ids,'b','up'),ids);
  assert.deepEqual(editPlaylistTracks(ids,'a','down'),ids);
  assert.deepEqual(editPlaylistTracks(ids,'missing','remove'),ids);
  assert.deepEqual(editPlaylistTracks(ids,'b','remove'),['a']);
  assert.deepEqual(ids,['b','a']);
});

test('cover import rejects unsupported content and oversized images before decoding',async()=>{
  await assert.rejects(preparePlaylistCover(new Blob(['<svg/>'],{type:'image/svg+xml'})),/Escolha uma imagem/);
  await assert.rejects(preparePlaylistCover({type:'image/png',size:12*1024*1024+1}),/12 MB/);
});

test('a new playlist is persisted, selected and available again after recovery',async()=>{
  const h=harness();await h.click('new-playlist');
  assert.equal(h.$('playlist-editor').open,true);
  h.$('playlist-name').value='Meu forró';
  await h.$('playlist-editor-tracks').fire('change',{target:{matches:()=>true,dataset:{pickTrack:'b'},checked:true}});
  await h.$('playlist-editor-tracks').fire('change',{target:{matches:()=>true,dataset:{pickTrack:'a'},checked:true}});
  await h.$('playlist-form').fire('submit');
  const stored=[...h.persisted.values()][0];
  assert.equal(stored.name,'Meu forró');assert.deepEqual(stored.trackIds,['b','a']);
  assert.equal(h.selected,stored.id);assert.equal(h.$('playlist-editor').open,false);
  const restored=harness();restored.ui.restore([...h.persisted.values()]);restored.ui.select(stored.id);
  assert.deepEqual(restored.ui.tracks().map(track=>track.id),['b','a']);
});

test('renaming and reordering retain the existing cover Blob and do not duplicate records',async()=>{
  const h=harness();const cover=new Blob(['cover'],{type:'image/jpeg'});h.ui.restore([record({cover})]);h.ui.select('p');
  await h.click('edit-playlist');h.$('playlist-name').value='Meu xote';
  await h.click('playlist-editor-tracks',{orderTrack:'a',order:'up'});
  await h.$('playlist-form').fire('submit');
  const stored=h.persisted.get('p');
  assert.equal(stored.name,'Meu xote');assert.deepEqual(stored.trackIds,['a','b']);assert.equal(await stored.cover.text(),'cover');assert.equal(h.ui.records.length,1);
});

test('a failed save leaves the playlist and draft intact for retry',async()=>{
  const h=harness({fail:true});h.ui.restore([record()]);h.ui.select('p');await h.click('edit-playlist');
  h.$('playlist-name').value='Novo nome';await h.$('playlist-form').fire('submit');
  assert.equal(h.ui.active.name,'Pé de serra');assert.equal(h.$('playlist-editor').open,true);assert.equal(h.$('playlist-name').value,'Novo nome');
  assert.match(h.$('playlist-editor-message').textContent,/Não foi possível salvar/);assert.equal(h.$('save-playlist').disabled,false);
  h.broken=false;await h.$('playlist-form').fire('submit');assert.equal(h.persisted.get('p').name,'Novo nome');
});

test('session-only playlists are identified honestly instead of claiming durable storage',async()=>{
  const h=harness({sessionOnly:true});await h.click('new-playlist');h.$('playlist-name').value='Temporária';await h.$('playlist-form').fire('submit');
  assert.equal(h.ui.records.length,1);assert.equal(h.ui.temporaryCount,1);assert.equal(h.persisted.size,0);assert.match(h.notices.at(-1),/só nesta sessão/);
});

test('track menu adds a track once, plays playlist order, and removes only its membership',async()=>{
  const h=harness();h.ui.restore([record({trackIds:['b']})]);h.ui.select('p');h.ui.openTrackMenu('a');
  await h.click('track-playlists',{addToPlaylist:'p'});assert.deepEqual(h.persisted.get('p').trackIds,['b','a']);
  await h.click('playlist-play');assert.deepEqual(h.plays,[['b','a']]);
  h.ui.openTrackMenu('a');await h.click('remove-from-playlist');assert.deepEqual(h.persisted.get('p').trackIds,['b']);assert.equal(tracks.length,3);
});

test('playlist deletion is confirmed and retains every library file',async()=>{
  const h=harness();h.ui.restore([record()]);h.ui.select('p');h.persisted.set('p',record());await h.click('edit-playlist');await h.click('delete-playlist');
  assert.equal(h.$('playlist-delete-dialog').open,true);assert.equal(h.ui.records.length,1);
  await h.click('confirm-delete-playlist');assert.equal(h.ui.records.length,0);assert.equal(h.persisted.size,0);assert.equal(h.selected,null);assert.equal(tracks.length,3);
});

test('a file removal can prepare all playlist references for the same storage transaction',()=>{
  const h=harness();h.ui.restore([record(),record({id:'q',name:'Outra',trackIds:['a','c']})]);
  assert.deepEqual(h.ui.withoutTrackRecords('a').map(value=>value.trackIds),[['b'],['c']]);
  assert.deepEqual(h.ui.records.map(value=>value.trackIds),[['b','a'],['a','c']]);
  h.ui.forgetTrack('a');assert.deepEqual(h.ui.records.map(value=>value.trackIds),[['b'],['c']]);
});

test('playlist names and metadata are escaped before insertion into dynamic markup',()=>{
  const h=harness();h.ui.restore([record({name:'<img src=x onerror=bad()>'})]);h.ui.render();
  assert.match(h.$('playlist-grid').innerHTML,/&lt;img/);assert.doesNotMatch(h.$('playlist-grid').innerHTML,/<img src=x/);
});

test('catalog refresh keeps temporarily unavailable playlist references on restore and rename',async()=>{
 const h=harness();h.ui.restore([record({trackIds:['b','not-indexed-yet','a']})]);
 assert.deepEqual(h.ui.records[0].trackIds,['b','not-indexed-yet','a']);
 h.ui.openEditor('p');h.$('playlist-name').value='Renomeada';await h.$('playlist-form').fire('submit');
 assert.equal(h.persisted.get('p').name,'Renomeada');assert.deepEqual(h.ui.records[0].trackIds,['b','not-indexed-yet','a']);
});
