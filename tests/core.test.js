import test from 'node:test';
import assert from 'node:assert/strict';
import { formatTime, parseFilename, filterTracks, sortTracks, shuffleArray, upcomingIds, nextId, readTags, fileSignature } from '../app/src/main/assets/www/core.js';

const tracks = [
  {id:'a',title:'Órbita',artist:'Estúdio ONDA',album:'Sessão ONDA',demo:true,addedAt:1},
  {id:'b',title:'À deriva',artist:'Jooj',album:'Meu som',demo:false,addedAt:3},
  {id:'c',title:'Horizonte',artist:'Ana',album:'Meu som',demo:false,addedAt:2}
];

test('formats durations and handles unavailable or invalid metadata',()=>{
  assert.equal(formatTime(193.8),'3:13');
  assert.equal(formatTime(0),'0:00');
  assert.equal(formatTime(3601),'60:01');
  for(const invalid of [NaN,Infinity,undefined,-1]) assert.equal(formatTime(invalid),'–:––');
});

test('extracts filenames without truncating a title containing a hyphen',()=>{
  assert.deepEqual(parseFilename('Jooj - Minha música - Ao vivo.mp3'),{artist:'Jooj',title:'Minha música - Ao vivo'});
  assert.deepEqual(parseFilename('Minha_música.flac'),{artist:'Artista desconhecido',title:'Minha música'});
});

test('search ignores case and accents and composes with favorites and import filters',()=>{
  const liked=new Set(['a','b']);
  assert.deepEqual(filterTracks(tracks,'all',' orbita ',liked).map(t=>t.id),['a']);
  assert.deepEqual(filterTracks(tracks,'favorites','MEU SOM',liked).map(t=>t.id),['b']);
  assert.deepEqual(filterTracks(tracks,'imports','',liked).map(t=>t.id),['b','c']);
  assert.deepEqual(filterTracks(tracks,'demos','',liked).map(t=>t.id),['a']);
  assert.deepEqual(filterTracks(tracks,'favorites','inexistente',liked),[]);
});

test('sort does not mutate the source library',()=>{
  assert.deepEqual(sortTracks(tracks,'recent').map(t=>t.id),['b','c','a']);
  assert.deepEqual(sortTracks(tracks,'title').map(t=>t.id),['b','c','a']);
  assert.deepEqual(sortTracks(tracks,'artist').map(t=>t.id),['c','a','b']);
  assert.deepEqual(tracks.map(t=>t.id),['a','b','c']);
});

test('shuffle retains every track exactly once and leaves its input unchanged',()=>{
  const queue=['a','b','c','d'];
  const shuffled=shuffleArray(queue,()=>0);
  assert.deepEqual([...shuffled].sort(),queue);
  assert.notDeepEqual(shuffled,queue);
  assert.deepEqual(queue,['a','b','c','d']);
});

test('the queue ends automatically unless repeating and manual next can wrap',()=>{
  const queue=['a','b','c'];
  assert.equal(nextId(queue,'b',{automatic:true}),'c');
  assert.equal(nextId(queue,'c',{automatic:true}),null);
  assert.equal(nextId(queue,'c',{automatic:true,repeat:'all'}),'a');
  assert.equal(nextId(queue,'b',{automatic:true,repeat:'one'}),'b');
  assert.equal(nextId(queue,'b',{repeat:'one'}),'c');
  assert.equal(nextId(queue,'c'),'a');
  assert.equal(nextId(queue,'a',{direction:-1}),'c');
  assert.equal(nextId([],'a'),null);
});

test('upcoming tracks respect repeat-all without duplicating the active track',()=>{
  assert.deepEqual(upcomingIds(['a','b','c'],'b'),['c']);
  assert.deepEqual(upcomingIds(['a','b','c'],'b','all'),['c','a']);
  assert.deepEqual(upcomingIds(['a'],'a','all'),[]);
});

function synchsafe(n){return Buffer.from([(n>>21)&127,(n>>14)&127,(n>>7)&127,n&127]);}
function id3Blob(version, frames){
  const body=Buffer.concat(frames.map(([id, content])=>{
    const size=Buffer.alloc(4);
    if(version===3)size.writeUInt32BE(content.length);else synchsafe(content.length).copy(size);
    return Buffer.concat([Buffer.from(id),size,Buffer.alloc(2),content]);
  }));
  return new Blob([Buffer.concat([Buffer.from([73,68,51,version,0,0]),synchsafe(body.length),body,Buffer.alloc(20)])]);
}
const text = value=>Buffer.concat([Buffer.from([3]),Buffer.from(value)]);

for(const version of [3,4]) test(`reads ID3v2.${version} title, artist, album and embedded cover`,async()=>{
  const image=Buffer.from([137,80,78,71,13,10,26,10]);
  const cover=Buffer.concat([Buffer.from([3]),Buffer.from('image/png\0'),Buffer.from([3,0]),image]);
  const tags=await readTags(id3Blob(version,[['TIT2',text('Canção de Jooj')],['TPE1',text('Jooj')],['TALB',text('Meu álbum')],['APIC',cover]]));
  assert.equal(tags.title,'Canção de Jooj');assert.equal(tags.artist,'Jooj');assert.equal(tags.album,'Meu álbum');
  assert.equal(tags.cover.type,'image/png');
  assert.deepEqual(Buffer.from(await tags.cover.arrayBuffer()),image);
});

test('falls back to ID3v1 and tolerates malformed or untagged files',async()=>{
  const tail=Buffer.alloc(128);tail.write('TAG');tail.write('Meu som',3);tail.write('Jooj',33);tail.write('Meu album',63);
  const tags=await readTags(new Blob([Buffer.alloc(100),tail]));
  assert.equal(tags.title,'Meu som');assert.equal(tags.artist,'Jooj');
  assert.deepEqual(await readTags(new Blob(['not an mp3'])),{});
  assert.deepEqual(await readTags(new Blob([Buffer.from([73,68,51,4,0,0,127,127,127,127])])),{});
});

test('duplicate identity distinguishes same-name files with different sizes or dates',()=>{
  const source={name:'Song.mp3',size:100,lastModified:42};
  assert.equal(fileSignature(source),fileSignature({...source}));
  assert.notEqual(fileSignature(source),fileSignature({...source,size:101}));
  assert.notEqual(fileSignature(source),fileSignature({...source,lastModified:43}));
});
