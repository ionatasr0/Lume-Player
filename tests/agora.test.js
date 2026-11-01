import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import {agoraSourceIds,agoraQueue,agoraAutoQueue,agoraSummary} from '../app/src/main/assets/www/android-agora.js';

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
  assert.match(read('kotlin/com/interbus/ondaplayer/OndaSettings.kt'),/"resumido", "agora"/);
  assert.match(read('assets/www/android-compose-settings.js'),/'resumido','agora'/);
  assert.match(read('assets/www/android-compose-home.js'),/__ondaAgoraAction/);
  assert.match(read('assets/www/android-compose-home.js'),/__ondaAgoraData/);
  assert.match(read('assets/www/app.js'),/globalThis\.__ondaAgoraAction=/);
  assert.match(read('kotlin/com/interbus/ondaplayer/ComposeHomeHost.kt'),/HomeAgora\(/);
  assert.match(read('kotlin/com/interbus/ondaplayer/OndaPlayerActivity.kt'),/agora=agora/);
  // No hotbar in Agora: only the player at the bottom; Configurações and search at the top of the Home.
  assert.match(read('assets/www/main-screens.css'),/body\[data-home-style="agora"\] #onda-navigation\{display:none!important\}/);
  assert.match(read('assets/www/android-compose-home.js'),/action==='settings'\)doc\.getElementById\('section-settings'\)/);
  assert.match(read('kotlin/com/interbus/ondaplayer/ComposeHomeHost.kt'),/onClickLabel="Configurações"/);
});
