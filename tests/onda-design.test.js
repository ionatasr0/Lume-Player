// Onda 2026 — design: pastas em árvore, abertura e barra de 5 abas.
import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import path from 'node:path';
import {fileURLToPath} from 'node:url';
import {groupFolders,folderTree,treeNode,treeChildren,parentPath} from '../app/src/main/assets/www/android-folders.js';

const root=fileURLToPath(new URL('..',import.meta.url));
const www=file=>readFileSync(path.join(root,'app/src/main/assets/www',file),'utf8');
const track=(id,volume,relativePath)=>({id,title:id,fileName:id+'.mp3',nativeSource:{provider:'mediastore',volume,relativePath}});

test('pastas em árvore: armazenamento › pastas, contagem acumulada e músicas próprias',()=>{
  const tracks=[track('a','external_primary','Music/Rock/'),track('b','external_primary','Music/Rock/'),track('c','external_primary','Music/Rock/Live/'),
    track('d','external_primary','Music/'),track('e','1234-ABCD','Download/'),track('f','external_primary','Download/WhatsApp Audio/')];
  const roots=folderTree(groupFolders(tracks));
  assert.deepEqual(roots.map(r=>r.storage),['Armazenamento interno','Cartão SD'],'interno primeiro');
  assert.equal(roots[0].count,5);assert.equal(roots[1].count,1);
  const music=treeNode(roots,['Armazenamento interno','Music']);
  assert.equal(music.count,4);assert.equal(music.group.tracks.length,1,'Music tem uma música própria');
  assert.deepEqual(treeChildren(music).map(n=>n.name),['Rock']);
  const rock=treeNode(roots,['Armazenamento interno','Music','Rock']);
  assert.equal(rock.count,3);assert.equal(rock.group.tracks.length,2);assert.deepEqual(treeChildren(rock).map(n=>n.name),['Live']);
  assert.equal(treeNode(roots,['Armazenamento interno','Nada']),null);
  assert.deepEqual(parentPath(rock.group),['Armazenamento interno','Music']);
});

import {groupTracks,groupMembers} from '../app/src/main/assets/www/android-groups.js';
test('Biblioteca por artista e por gênero: acentos e caixa juntam, desconhecidos no fim',()=>{
  const t=[{id:1,title:'B',artist:'Tim Maia',album:'Racional',trackNumber:2,genre:'Soul'},{id:2,title:'A',artist:'tim maia',album:'Racional',trackNumber:1,genre:'soul'},
    {id:3,title:'C',artist:'Elis Regina',album:'Elis',genre:'MPB'},{id:4,title:'D',artist:'Artista desconhecido'},{id:5,title:'V',artist:'X',kind:'video'},{id:6,title:'Demo',artist:'Onda',demo:true}];
  const artists=groupTracks(t,'artists');
  assert.deepEqual(artists.map(g=>[g.name,g.tracks.length]),[['Elis Regina',1],['Tim Maia',2],['Artista desconhecido',1]]);
  assert.deepEqual(groupTracks(t,'genres').map(g=>g.name),['MPB','Soul','Sem gênero']);
  assert.deepEqual(groupMembers(t,'artists','tim maia').map(x=>x.id),[2,1],'ordem do álbum');
  assert.deepEqual(groupTracks(t,'artists','eli').map(g=>g.name),['Elis Regina']);
  assert.deepEqual(groupTracks(t,'nada'),[]);
});

import {cleanGenre} from '../app/src/main/assets/www/android-groups.js';
test('gêneros: códigos ID3 viram nomes e listas ficam no primeiro gênero',()=>{
  assert.equal(cleanGenre('(17)'),'Rock');assert.equal(cleanGenre('17'),'Rock');assert.equal(cleanGenre('(17)Rock Nacional'),'Rock Nacional');
  assert.equal(cleanGenre('MPB; Samba'),'MPB');assert.equal(cleanGenre('Pop/Rock'),'Pop');assert.equal(cleanGenre(''),'');assert.equal(cleanGenre('(999)'),'');
  const www=f=>readFileSync(path.join(root,'app/src/main/assets/www',f),'utf8');
  assert.match(www('core.js'),/TCON:'genre'/);assert.match(www('core.js'),/GENRE:'genre'/);assert.match(www('android-library-engine.js'),/'genre'\]/);
  const java=readFileSync(path.join(root,'app/src/main/java/com/interbus/ondaplayer/AndroidMusicDiscovery.java'),'utf8');
  assert.match(java,/AudioColumns\.GENRE/);assert.match(java,/METADATA_KEY_GENRE/);
});
