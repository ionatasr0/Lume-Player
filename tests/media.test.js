import test from 'node:test';
import assert from 'node:assert/strict';
import { mediaInfo, formatTechnical, readTags, readFlacTags, filterTracks } from '../app/src/main/assets/www/core.js';

test('accepts FLAC with missing or legacy MIME types and preserves audio-only containers',()=>{
  for(const type of ['', 'application/octet-stream', 'audio/x-flac']) {
    assert.deepEqual(mediaInfo({name:'CANÇÃO.FLAC',type}),{kind:'audio',mime:'audio/flac',format:'FLAC'});
  }
  assert.deepEqual(mediaInfo({name:'Som.webm',type:'audio/webm'}),{kind:'audio',mime:'audio/webm',format:'WEBM'});
  assert.deepEqual(mediaInfo({name:'Som.mp4',type:'audio/mp4'}),{kind:'audio',mime:'audio/mp4',format:'MP4'});
  assert.equal(mediaInfo({name:'notas.txt',type:'text/plain'}),null);
});

test('imports common video containers and accepts a video MIME without an extension',()=>{
  for(const name of ['clip.mp4','clip.WEBM','clip.m4v','clip.ogv','clip.mov']) assert.equal(mediaInfo({name,type:''}).kind,'video');
  assert.deepEqual(mediaInfo({name:'Camera',type:'video/mp4'}),{kind:'video',mime:'video/mp4',format:'MP4'});
  assert.deepEqual(mediaInfo({name:'clip.mp4',type:'application/octet-stream'}),{kind:'video',mime:'video/mp4',format:'MP4'});
});

test('video filter composes with search without including audio-only files',()=>{
  const library=[{id:'a',kind:'audio',title:'Ensaio',artist:'Jooj',album:'2026'},{id:'v',kind:'video',title:'Ensaio ao vivo',artist:'Jooj',album:'2026'}];
  assert.deepEqual(filterTracks(library,'videos','joOj',new Set()).map(t=>t.id),['v']);
  assert.deepEqual(filterTracks(library,'videos','inexistente',new Set()),[]);
});

test('formats actual file quality with Brazilian decimals and video dimensions',()=>{
  assert.equal(formatTechnical({sampleRate:44100,bitDepth:24,channels:2}),'24 bits · 44,1 kHz · Estéreo');
  assert.equal(formatTechnical({sampleRate:96000,bitDepth:24,channels:1}),'24 bits · 96 kHz · Mono');
  assert.equal(formatTechnical({kind:'video',width:1920,height:1080}),'1920 × 1080');
  assert.equal(formatTechnical({}),'');
});

const be32=value=>{const b=Buffer.alloc(4);b.writeUInt32BE(value);return b;};
const le32=value=>{const b=Buffer.alloc(4);b.writeUInt32LE(value);return b;};
function streamInfo({rate=96000,depth=24,channels=2,samples=rate*2}={}) {
  const b=Buffer.alloc(34);
  b.writeUInt16BE(4096,0);b.writeUInt16BE(4096,2);
  const high=(rate*4096)+((channels-1)*512)+((depth-1)*16)+Math.floor(samples/4294967296);
  b.writeUInt32BE(high,10);b.writeUInt32BE(samples%4294967296,14);
  return b;
}
function vorbis(fields){
  const vendor=Buffer.from('ONDA Test');
  return Buffer.concat([le32(vendor.length),vendor,le32(fields.length),...fields.flatMap(text=>{const b=Buffer.from(text);return [le32(b.length),b];})]);
}
function picture(type,mime,image){
  const m=Buffer.from(mime);
  const d=Buffer.from('Capa da canção');
  return Buffer.concat([be32(type),be32(m.length),m,be32(d.length),d,be32(600),be32(600),be32(24),be32(0),be32(image.length),image]);
}
function flac(blocks){
  return new Blob([Buffer.from('fLaC'),...blocks.flatMap(([type,content],i)=>{
    const header=Buffer.alloc(4);header[0]=type | (i===blocks.length-1 ? 128 : 0);header.writeUIntBE(content.length,1,3);return [header,content];
  })]);
}

test('reads lossless stream info, Unicode comments, repeated artists and front cover',async()=>{
  const front=Buffer.from([137,80,78,71,13,10,26,10]);
  const other=Buffer.from([255,216,255,0]);
  const file=flac([[0,streamInfo()],[4,vorbis(['title=Canção do mar 🌊','ARTIST=Jooj','artist=Convidado','ALBUM=Sessão especial','ALBUMARTIST=Estúdio ONDA','TRACKNUMBER=4/12','DISCNUMBER=1/2'])],[6,picture(4,'image/jpeg',other)],[6,picture(3,'image/png',front)]]);
  const tags=await readTags(file);
  assert.equal(tags.format,'FLAC');assert.equal(tags.mime,'audio/flac');assert.equal(tags.kind,'audio');
  assert.equal(tags.title,'Canção do mar 🌊');assert.equal(tags.artist,'Jooj / Convidado');assert.equal(tags.album,'Sessão especial');
  assert.equal(tags.albumArtist,'Estúdio ONDA');assert.equal(tags.trackNumber,4);assert.equal(tags.discNumber,1);assert.equal(tags.bitDepth,24);assert.equal(tags.sampleRate,96000);assert.equal(tags.channels,2);assert.equal(tags.duration,2);
  assert.equal(tags.cover.type,'image/png');assert.deepEqual(Buffer.from(await tags.cover.arrayBuffer()),front);
});

test('preserves the full 36-bit sample count and does not require tags',async()=>{
  const samples=2**35+19573;
  const tags=await readFlacTags(flac([[0,streamInfo({rate:44100,depth:16,samples})]]));
  assert.equal(tags.duration,samples/44100);assert.equal(tags.bitDepth,16);
  assert.equal(tags.title,undefined);assert.equal(tags.artist,undefined);
});

test('does not fetch remote cover URLs and uses album artist when artist is missing',async()=>{
  const file=flac([[0,streamInfo()],[4,vorbis(['ALBUMARTIST=Estúdio ONDA'])],[6,picture(3,'-->',Buffer.from('https://invalid.example/cover.jpg'))]]);
  const tags=await readFlacTags(file);
  assert.equal(tags.artist,'Estúdio ONDA');assert.equal(tags.cover,undefined);
});

test('skips padding instead of reading the audio or an entire large file into memory',async()=>{
  const source=flac([[0,streamInfo()],[1,Buffer.alloc(4*1024*1024)],[4,vorbis(['TITLE=Leve'])]]);
  const reads=[];
  const file={size:source.size,slice:(start,end)=>{reads.push(end-start);return source.slice(start,end);}};
  const tags=await readFlacTags(file);
  assert.equal(tags.title,'Leve');assert.ok(Math.max(...reads)<1024);
});

test('malformed metadata never throws and retains previously read stream info',async()=>{
  const valid=flac([[0,streamInfo()],[4,Buffer.from([255,255,255,255,0,0,0,0])]]);
  const tags=await readFlacTags(valid);
  assert.equal(tags.sampleRate,96000);assert.equal(tags.title,undefined);
  assert.deepEqual(await readFlacTags(new Blob(['not flac'])),{});
  const truncated=new Blob([Buffer.from('fLaC'),Buffer.from([128,255,255,255])]);
  assert.equal((await readFlacTags(truncated)).format,'FLAC');
});
