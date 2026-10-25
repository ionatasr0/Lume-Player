// Onda 0.14.15.1 — Mais tocadas no Início, biblioteca sem Atividade recente, Seus fixados, álbuns quadrados e capa
// das playlists dentro do cartão com o Onda Glass.
import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import path from 'node:path';
import {fileURLToPath} from 'node:url';
import {cleanHistory,mostPlayed,homeHighlights} from '../app/src/main/assets/www/listening-history.js';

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
