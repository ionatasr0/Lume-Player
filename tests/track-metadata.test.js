import test from 'node:test';
import assert from 'node:assert/strict';
import {albumKey,hasAlbum,groupAlbums,sortAlbumTracks,cleanTrackEdit,supplementTags} from '../app/src/main/assets/www/track-metadata.js';
import {readTags} from '../app/src/main/assets/www/core.js';
const track=(id,extra={})=>({id,title:id,artist:'Banda ONDA',album:'Mar aberto',kind:'audio',artwork:'cover.svg',...extra});

test('albums normalize accents and spaces, and separate identically named albums by artist',()=>{
  const a=track('a',{album:'ÁGUAS  claras'}),b=track('b',{album:' águas claras ',artist:'BANDA onda'}),c=track('c',{album:'Águas claras',artist:'Outra banda'});
  assert.equal(albumKey(a),albumKey(b));assert.notEqual(albumKey(a),albumKey(c));
  const albums=groupAlbums([a,b,c]);assert.equal(albums.length,2);assert.deepEqual(albums.find(g=>g.tracks.length===2).tracks.map(t=>t.id),['a','b']);
});

test('album artist keeps guest appearances together without merging unrelated releases',()=>{
  const tracks=[track('Solo',{albumArtist:'ONDA'}),track('Participação',{artist:'ONDA / Jooj',albumArtist:'ONDA'}),track('Outro',{albumArtist:'Outro artista'})];
  const albums=groupAlbums(tracks);assert.equal(albums.length,2);assert.equal(albums.find(g=>g.artist==='ONDA').tracks.length,2);
  assert.equal(groupAlbums(tracks,'participacao')[0].tracks.length,2,'search finds the complete album');
});

test('missing album tags and videos never create a false shared album',()=>{
  const tracks=['','Seus arquivos','Seus vídeos','Álbum desconhecido','Unknown album','Sem álbum'].map((album,i)=>track(String(i),{album}));
  assert.ok(tracks.every(t=>!hasAlbum(t)));assert.deepEqual(groupAlbums([...tracks,track('video',{kind:'video'})]),[]);
});

test('album playback order follows disc and track numbers, then natural filenames, without mutating the library',()=>{
  const tracks=[track('disc2',{discNumber:2,trackNumber:1}),track('10',{fileName:'10 - Fim.mp3'}),track('2',{fileName:'2 - Meio.mp3'}),track('first',{trackNumber:1}),track('third',{trackNumber:3})];
  assert.deepEqual(sortAlbumTracks(tracks).map(t=>t.id),['first','third','2','10','disc2']);assert.equal(tracks[0].id,'disc2');
});

test('editing requires a title, bounds fields and supports untagged or collaborative albums',()=>{
  assert.equal(cleanTrackEdit({title:'  '},track('id')),null);
  const edit=cleanTrackEdit({title:'  Minha faixa 🌊 ',artist:' ',album:' Mar ',albumArtist:' Vários artistas '},track('id'));
  assert.deepEqual(edit,{title:'Minha faixa 🌊',artist:'Artista desconhecido',album:'Mar',albumArtist:'Vários artistas'});
  assert.equal(cleanTrackEdit({title:'x'.repeat(500)},track('id')).title.length,200);
  assert.equal(cleanTrackEdit({title:'Vídeo'},track('id',{kind:'video'})).album,'Seus vídeos');
});

test('metadata refresh supplements old records while preserving blobs, covers, IDs and saved names',()=>{
  const file=new Blob(['original']),cover=new Blob(['cover']),old=track('a',{file,cover,album:'Seus arquivos',title:'Meu nome salvo'});
  const next=supplementTags(old,{title:'Nome da tag',album:'Mar aberto',albumArtist:'Banda ONDA',trackNumber:2,sampleRate:96000,cover:new Blob(['other'])});
  assert.equal(next.id,old.id);assert.equal(next.file,file);assert.equal(next.cover,cover);assert.equal(next.title,'Meu nome salvo');assert.equal(next.album,'Mar aberto');assert.equal(next.trackNumber,2);assert.equal(next.sampleRate,96000);assert.equal(old.album,'Seus arquivos');
  const edited=supplementTags({...old,metadataEditedAt:123,albumArtist:''},{album:'Outra tag',albumArtist:'Outro artista',trackNumber:5});
  assert.equal(edited.album,'Seus arquivos');assert.equal(edited.albumArtist,'');assert.equal(edited.trackNumber,undefined);assert.equal(edited.tagVersion,2);
});

function id3(fields){
  const frames=Object.entries(fields).map(([name,value])=>{const body=Buffer.from('\x03'+value),header=Buffer.alloc(10);header.write(name,0);header.writeUInt32BE(body.length,4);return Buffer.concat([header,body]);});
  const body=Buffer.concat(frames),header=Buffer.from([73,68,51,3,0,0,0,0,0,0]);
  let n=body.length;for(let i=9;i>=6;i--){header[i]=n&127;n>>>=7;}
  return new Blob([header,body]);
}
test('MP3 tags include album artist, track and disc, including count suffixes',async()=>{
  const tags=await readTags(id3({TIT2:'Faixa',TPE1:'Banda e convidado',TPE2:'Banda',TALB:'O mesmo álbum',TRCK:'03/12',TPOS:'2/2'}));
  assert.equal(tags.albumArtist,'Banda');assert.equal(tags.album,'O mesmo álbum');assert.equal(tags.trackNumber,3);assert.equal(tags.discNumber,2);
});


test('refreshing an old library reads only the MP3 tag block or a tiny untagged header/tail',async()=>{
  for(const prefix of [new Blob([]),id3({TIT2:'Pequena tag',TPE2:'Banda'})]){
    const blob=new Blob([prefix,Buffer.alloc(6*1024*1024)]),reads=[];
    const file={size:blob.size,slice:(a,b)=>{const part=blob.slice(a,b);reads.push(part.size);return part;}};
    const tags=await readTags(file);assert.ok(Math.max(...reads)<=128);assert.ok(reads.reduce((a,b)=>a+b,0)<400);
    if(prefix.size){assert.equal(tags.title,'Pequena tag');assert.equal(tags.artist,'Banda');}
  }
});
