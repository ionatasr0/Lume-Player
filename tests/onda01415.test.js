// Onda 0.14.15.1 — Mais tocadas no Início, biblioteca sem Atividade recente, Seus fixados, álbuns quadrados e capa
// das playlists dentro do cartão com o Onda Glass.
import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import path from 'node:path';
import {fileURLToPath} from 'node:url';
import {cleanHistory,mostPlayed,homeHighlights} from '../app/src/main/assets/www/listening-history.js';
import {PIN_TYPES,PIN_KEY,cleanPins,loadPins,savePins,setPin,groupArtists,pinChoices,resolvePin} from '../app/src/main/assets/www/android-library-pins.js';

const root=fileURLToPath(new URL('..',import.meta.url));
const www=file=>readFileSync(path.join(root,'app/src/main/assets/www',file),'utf8');
const tracks=[
  {id:'a',title:'Alfa',artist:'Banda X',album:'Disco 1',trackNumber:2,artwork:'a.jpg'},
  {id:'b',title:'Beta',artist:'Banda X',album:'Disco 1',trackNumber:1,artwork:'a.jpg'},
  {id:'c',title:'Gama',artist:'Cantora Y',album:'Solo',artwork:'c.jpg'},
  {id:'d',title:'Sem nome',artist:'Artista desconhecido',artwork:'d.jpg'},
  {id:'v',title:'Clipe',artist:'Banda X',kind:'video'}
];
const playlists=[{id:'p1',name:'Treino',trackIds:['c','a','sumiu']},{id:'p2',name:'Vazia',trackIds:[]}];

test('Mais tocadas: ordena por quantas vezes tocou (empate: a mais recente) e ignora o que saiu da biblioteca',()=>{
  const history=cleanHistory({entries:{a:{lastPlayed:10,count:2},b:{lastPlayed:50,count:7},c:{lastPlayed:40,count:2},gone:{lastPlayed:99,count:50}}});
  const top=mostPlayed(tracks,history);
  assert.deepEqual(top.map(t=>[t.id,t.plays]),[['b',7],['c',2],['a',2]]);
  assert.equal(mostPlayed(tracks,history,2).length,2);
  assert.deepEqual(mostPlayed(tracks,cleanHistory()),[]);
  assert.deepEqual(homeHighlights(tracks,[],history,null).top.map(t=>t.id),['b','c','a']);
});

test('Início mostra Mais tocadas em no máximo 3 linhas (6 cartões) com o número de vezes',()=>{
  const shell=www('android-shell.js'),html=www('index.html');
  assert.match(shell,/top=mostPlayed\(tracks,history,6\)/);
  assert.match(shell,/class="recent-plays"/);
  assert.match(html,/<h2 id="home-recent-title">Mais tocadas<\/h2>/);
  assert.doesNotMatch(html,/>Últimas tocadas</);
});

test('Seus fixados: um de cada tipo, salvos no aparelho, limpos e resolvidos com a lista para tocar',()=>{
  assert.deepEqual(PIN_TYPES,['artist','album','track','playlist']);
  assert.deepEqual(cleanPins({artist:'Banda X',track:5,extra:'x'}),{artist:'Banda X',album:'',track:'',playlist:''});
  const store=new Map(),storage={getItem:k=>store.get(k)??null,setItem:(k,v)=>store.set(k,v)};
  assert.deepEqual(loadPins(storage),cleanPins());
  savePins(setPin(cleanPins(),'track','c'),storage);assert.equal(JSON.parse(store.get(PIN_KEY)).track,'c');
  assert.equal(loadPins(storage).track,'c');assert.deepEqual(setPin(loadPins(storage),'nope','x'),loadPins(storage));
  assert.deepEqual(groupArtists(tracks).map(a=>[a.name,a.tracks.length]),[['Banda X',2],['Cantora Y',1]],'sem vídeo e sem desconhecido');
  const data={tracks,playlists};
  assert.deepEqual(resolvePin('artist','Banda X',data).ids,['a','b']);
  const album=pinChoices('album',data)[0];assert.equal(album.title,'Disco 1');
  assert.deepEqual(resolvePin('album',album.id,data).ids,['b','a'],'álbum na ordem das faixas');
  assert.deepEqual(resolvePin('track','c',data).ids,['c']);
  assert.deepEqual(resolvePin('playlist','p1',data).ids,['c','a'],'pula faixa que saiu');
  assert.equal(resolvePin('track','gone',data),null);assert.equal(resolvePin('track','v',data),null,'vídeo não é música');
  assert.deepEqual(pinChoices('track',data,'gáma').map(c=>c.id),['c'],'busca sem acento');
  assert.deepEqual(pinChoices('playlist',data).map(c=>c.id),['p1','p2']);
});

test('Biblioteca: sem Atividade recente; Seus fixados, picker, álbuns quadrados e capa dentro do vidro',()=>{
  const html=www('index.html'),app=www('app.js'),css=www('android-neutral.css');
  assert.doesNotMatch(html,/collection-recent|Atividade recente/);
  assert.match(html,/<section class="library-pins"[^>]*>.*id="library-pins" class="pin-grid"/);
  assert.match(html,/<dialog id="pin-dialog"/);assert.match(html,/id="pin-search"/);assert.match(html,/id="pin-remove"[^>]*hidden/);
  assert.match(app,/import \{setupLibraryPins\} from '\.\/android-library-pins\.js';/);assert.match(app,/libraryPins\?\.render\(\)/);
  assert.match(css,/\.pin-grid\{display:grid;grid-template-columns:repeat\(2,minmax\(0,1fr\)\)/);
  assert.match(css,/#album-grid\.album-grid\{display:grid;grid-template-columns:repeat\(2,minmax\(0,1fr\)\)/);
  assert.match(css,/#album-grid \.album-card>img\{width:100%;height:auto;aspect-ratio:1/);
  assert.match(css,/html\[data-glass=true\] #playlist-grid \.playlist-card\{padding:8px 4px 8px 8px;border-radius:var\(--radius-control\);overflow:hidden\}/);
});

