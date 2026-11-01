import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import {agoraSourceIds,agoraQueue,agoraAutoQueue,agoraSummary,agoraCollections,agoraList,agoraListIds,agoraSearch,agoraGroups} from '../app/src/main/assets/www/android-agora.js';

const read=path=>readFileSync(new URL('../app/src/main/'+path,import.meta.url),'utf8');
const tracks=[
  {id:'a',title:'A Árvore da Cruz',format:'FLAC',addedAt:5},{id:'b',title:'The Reason',format:'MP3',addedAt:9},
  {id:'c',title:'This Song',format:'FLAC',addedAt:1},{id:'d',title:'Demo',demo:true,format:'FLAC'},{id:'v',kind:'video',format:'MP4'}
];
const lib={tracks,favorites:new Set(['b','d']),folders:[{id:'f1',label:'Hinos',tracks:[tracks[0],tracks[2]]}],playlists:[{id:'p1',name:'Rock 2000',trackIds:['b','zz']}],recent:[tracks[2]],most:[tracks[1],tracks[0]]};

test('Onda Agora: each source plays only real songs of the library',()=>{
  assert.deepEqual(agoraSourceIds('fav',lib),['b']);
  assert.deepEqual(agoraSourceIds('flac',lib),['a','c']);
  assert.deepEqual(agoraSourceIds('recent',lib),['c']);
  assert.deepEqual(agoraSourceIds('new',lib),['b','a','c']);
  assert.deepEqual(agoraSourceIds('folder:f1',lib),['a','c']);
  assert.deepEqual(agoraSourceIds('playlist:p1',lib),['b']);
  assert.deepEqual(agoraSourceIds('folder:nope',lib),[]);
  assert.deepEqual(agoraSourceIds('x',lib),[]);
});
test('Onda Agora: a moment joins its sources once, shuffled',()=>{
  const q=agoraQueue(['fav','folder:f1','flac'],lib,{random:()=>0});
  assert.deepEqual([...q].sort(),['a','b','c']);
  assert.deepEqual(agoraQueue(null,lib),[]);
});
test('Onda Agora: Automático keeps the playing song first',()=>{
  const q=agoraAutoQueue(lib,{currentId:'c',random:()=>.5});
  assert.equal(q[0],'c');assert.deepEqual([...q].sort(),['a','b','c']);
  assert.ok(agoraAutoQueue({tracks},{random:()=>0}).length===3,'without history it plays the library');
});
test('Onda Agora: summary counts and choices for the native Home',()=>{
  const s=agoraSummary(lib);
  assert.deepEqual(s.counts,{folders:1,playlists:1,favorites:1,flac:2});
  assert.deepEqual(s.folders,[{id:'f1',name:'Hinos',count:2}]);
  assert.deepEqual(s.playlists,[{id:'p1',name:'Rock 2000',count:2}]);
});
test('Onda Agora is a Home style wired end to end',()=>{
  assert.match(read('kotlin/com/interbus/ondaplayer/OndaSettings.kt'),/Key\.Choice\("homeStyle", "agora", listOf\("agora"\)\)/);
  assert.match(read('assets/www/android-compose-settings.js'),/const style='agora';/);
  assert.match(read('java/com/interbus/ondaplayer/MainActivity.java'),/composeHome\.back\(\)/,'back closes a list opened inside the Home');
  assert.doesNotMatch(read('kotlin/com/interbus/ondaplayer/ExpandedPlayerScreen.kt'),/AgoraWave\(/,'no wave in the player');
  // No blurred Dinâmico background and no vinyl cover in the player; old saved values fall back.
  const player=read('kotlin/com/interbus/ondaplayer/OndaPlayerActivity.kt');
  assert.match(player,/if\(it=="off"\)"off" else "reduced"/);assert.match(player,/coverStyle="cover"/);
  const settings=read('kotlin/com/interbus/ondaplayer/SettingsScreen.kt');
  assert.doesNotMatch(settings,/"dynamic" to t\("Dinâmico"/);assert.doesNotMatch(settings,/"vinyl" to t\("Vinil"/);
  assert.match(read('assets/www/android-compose-home.js'),/__ondaAgoraAction/);
  assert.match(read('assets/www/android-compose-home.js'),/__ondaAgoraData/);
  assert.match(read('assets/www/app.js'),/globalThis\.__ondaAgoraAction=/);
  assert.match(read('kotlin/com/interbus/ondaplayer/ComposeHomeHost.kt'),/HomeAgora\(/);
  assert.match(read('kotlin/com/interbus/ondaplayer/OndaPlayerActivity.kt'),/agora=agora/);
  assert.match(read('assets/www/main-screens.css'),/bottom:calc\(10px \+ var\(--safe-bottom\)\)/,'no chin under the miniplayer');
  // No hotbar in Agora: only the player at the bottom; Configurações and search at the top of the Home.
  assert.match(read('assets/www/main-screens.css'),/body\.native-home-owned\[data-home-style="agora"\] #onda-navigation\{display:none!important\}/);
  assert.match(read('assets/www/android-compose-home.js'),/action==='settings'\)doc\.getElementById\('section-settings'\)/);
  assert.match(read('kotlin/com/interbus/ondaplayer/HomeAgora.kt'),/RoundIcon\("Configurações"/);
});

const lib2={tracks:[
  {id:'t1',title:'Until I Know',artist:'Panchiko',album:'Failed at Math(s)',addedAt:3,format:'FLAC'},
  {id:'t2',title:'Failed at Math(s)',artist:'Panchiko',album:'Failed at Math(s)',addedAt:4},
  {id:'t3',title:'Life Goes On',artist:'BTS',album:'BE',addedAt:9},
  {id:'t4',title:'Sem álbum',artist:'',addedAt:1},{id:'d',title:'Demo',artist:'Onda',demo:true}],
  favorites:new Set(['t3']),playlists:[{id:'p',name:'Noite',trackIds:['t3','t1']}],most:[],recent:[]};

test('Novo Onda: artists and albums come from the songs, most songs first; songs row starts with the newest',()=>{
  const g=agoraGroups(lib2.tracks);
  assert.deepEqual(g.artists.map(a=>[a.name,a.ids.length]),[['Panchiko',2],['Artista desconhecido',1],['BTS',1]]);
  assert.deepEqual(g.albums.map(a=>a.name),['BE','Failed at Math(s)'],'albums: most recently added first');
  assert.equal(agoraGroups(lib2.tracks),g,'computed once per library');
  const c=agoraCollections(lib2);
  assert.deepEqual(c.songs.map(s=>s.id),['t3','t2','t1','t4']);assert.equal(c.all,4);
  assert.equal(c.artists[0].key,'panchiko');assert.equal(c.albums[0].art,'t3');
});
test('Novo Onda: lists open inside the Início, 60 at a time, and play in the order shown',()=>{
  const all=agoraList('all','',lib2);
  assert.equal(all.title,'Todas as músicas');assert.equal(all.subtitle,'4 músicas');assert.equal(all.playable,true);
  assert.deepEqual(all.items.map(i=>i.title),['Failed at Math(s)','Life Goes On','Sem álbum','Until I Know']);
  assert.deepEqual(agoraList('all','',lib2,{offset:3}).items.map(i=>i.id),['t1']);
  assert.deepEqual(agoraListIds('all','',lib2),['t2','t3','t4','t1']);
  const artist=agoraList('artist','panchiko',lib2);assert.equal(artist.title,'Panchiko');assert.deepEqual(artist.items.map(i=>i.id),['t2','t1']);
  const albums=agoraList('albums','',lib2);assert.equal(albums.playable,false);assert.equal(albums.subtitle,'2 álbuns');
  const album=agoraList('album',albums.items.find(a=>a.name==='Failed at Math(s)').key,lib2);assert.equal(album.title,'Failed at Math(s)');assert.equal(album.subtitle,'Panchiko');
  const lists=agoraList('playlists','',lib2);assert.deepEqual(lists.items[0],{kind:'playlist',key:'p',name:'Noite',count:2,art:'t3'});
  assert.deepEqual(agoraListIds('playlist','p',lib2),['t3','t1']);
  assert.deepEqual(agoraListIds('fav','',lib2),['t3']);
});
test('Novo Onda: search finds artists, albums and songs; empty search finds nothing',()=>{
  const r=agoraSearch('panch',lib2);
  assert.deepEqual(r.map(i=>i.kind),['artist','album','song','song']);
  assert.deepEqual(agoraSearch('',lib2),[]);
  const page=agoraList('search','life',lib2);assert.equal(page.playable,true);assert.deepEqual(page.items.map(i=>i.id),['t3']);
  assert.equal(agoraList('search','zzz',lib2).playable,false);
});
