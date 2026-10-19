import test from 'node:test';
import assert from 'node:assert/strict';
import {readFile,mkdtemp,rm} from 'node:fs/promises';
import {execFileSync} from 'node:child_process';
import {tmpdir} from 'node:os';
import path from 'node:path';
import {fileURLToPath} from 'node:url';
import {mergeNativeFormat} from '../app/src/main/assets/www/android-format.js';
import {directRecord} from '../app/src/main/assets/www/android-library.js';
import {collectMusic} from '../app/src/main/assets/www/music-discovery.js';
import {cleanHistory,recordListen,homeHighlights,createListeningObserver,mergeListeningHistory} from '../app/src/main/assets/www/listening-history.js';
import {cleanAppearance} from '../app/src/main/assets/www/appearance.js';
const root=fileURLToPath(new URL('../',import.meta.url));
const flac={format:'FLAC',mime:'audio/flac',kind:'audio',sampleRate:44100,bitDepth:24,channels:2,formatVerified:true,nativeFormatVersion:1};
test('verified stream data repairs an MP3 label while preserving edits, IDs and the original reference',()=>{
  const track={id:'old',title:'Meu nome',format:'MP3',addedAt:12,nativeSource:{provider:'document',uri:'content://original'},cover:new Blob(['cover'])};
  const fixed=mergeNativeFormat(track,flac);assert.equal(fixed.format,'FLAC');assert.equal(fixed.id,track.id);assert.equal(fixed.title,track.title);assert.equal(fixed.nativeSource,track.nativeSource);assert.equal(fixed.cover,track.cover);assert.equal(track.format,'MP3');
  assert.equal(mergeNativeFormat(track,{...flac,formatVerified:false}),track);
});
test('legacy linking preserves user metadata but cannot put an old MP3 badge over verified FLAC',()=>{
  const old={id:'same-id',format:'MP3',title:'Nome editado',metadataEditedAt:123,file:new Blob(['old']),contentHash:'same'};
  const record=directRecord({...flac,id:old.id,fileName:'mislabelled.mp3',nativeSource:{provider:'document',uri:'content://music'},contentHash:'same',legacyLink:true},old);
  assert.equal(record.format,'FLAC');assert.equal(record.title,old.title);assert.equal(record.id,old.id);assert.equal(record.file,undefined);assert.equal(record.bitDepth,24);
});
test('the FLAC discovery filter follows verified bytes, including misleading MP3 names and MIME',async()=>{
  const entry={...flac,id:'one',fileName:'Mislabelled.mp3',fileSize:42,contentHash:'hash',nativeSource:{provider:'document',uri:'content://music/one'},path:'Mislabelled.mp3'};
  let result=await collectMusic([entry],{flacOnly:true});assert.equal(result.tracks.length,1);assert.equal(result.tracks[0].format,'FLAC');
  result=await collectMusic([{...entry,fileName:'False.flac',format:'MP3',mime:'audio/mpeg'}],{flacOnly:true});assert.equal(result.tracks.length,0);assert.equal(result.stats.excluded,1);
  result=await collectMusic([{...entry,path:'WhatsApp/one.mp3'}],{flacOnly:true});assert.equal(result.tracks.length,0);
});
test('real playback creates recent history; failed opens, seek jumps and pause/resume do not inflate it',()=>{
  const ids=[],observe=createListeningObserver(id=>ids.push(id));
  observe({trackId:'a',time:0,playing:false});observe({trackId:'a',time:0,playing:true});assert.deepEqual(ids,[]);
  observe({trackId:'a',time:40,playing:true});assert.deepEqual(ids,[]);observe({trackId:'a',time:40.5,playing:true});observe({trackId:'a',time:41,playing:true});assert.deepEqual(ids,['a']);
  observe({trackId:'a',time:41,playing:false});observe({trackId:'a',time:42,playing:true});assert.deepEqual(ids,['a']);
  observe({trackId:'b',time:0,playing:true});observe({trackId:'b',time:1,playing:true});assert.deepEqual(ids,['a','b']);
});
test('home preferences and history survive restart and ignore deleted tracks without modifying playlists',()=>{
  let history=cleanHistory();history=recordListen(history,'a',100);history=recordListen(history,'b',200);history=recordListen(history,'a',300);history.preferredArtist='Artista B';
  history=cleanHistory(JSON.parse(JSON.stringify(history)));
  const tracks=[{id:'a',artist:'Artista A'},{id:'b',artist:'Artista B'}],records=[{id:'p',trackIds:['a']},{id:'p2',trackIds:['b']}],before=JSON.stringify(records);
  const home=homeHighlights(tracks,records,history,'p2');assert.deepEqual(home.recent.map(t=>t.id),['a','b']);assert.equal(home.playlist.id,'p2');assert.equal(home.artist.name,'Artista B');assert.equal(history.entries.a.count,2);
  assert.deepEqual(homeHighlights([tracks[1]],records,history,'removed').recent.map(t=>t.id),['b']);assert.equal(JSON.stringify(records),before);
  assert.equal(homeHighlights(tracks,records,cleanHistory(),null).artist,null);
});
test('AMOLED persists as its own theme with the existing independent glass preference',()=>{
  assert.deepEqual(cleanAppearance({theme:'amoled',glass:true}),{theme:'amoled',glass:true});assert.deepEqual(cleanAppearance({theme:'light',glass:false}),{theme:'light',glass:false});
});
test('background native listening merges into home without double-counting or losing the selected artist',()=>{
  const local={...recordListen(cleanHistory(),'a',100),preferredArtist:'Escolha manual'},native={entries:{a:{count:1,lastPlayed:100},b:{count:3,lastPlayed:300}}};
  const merged=mergeListeningHistory(local,native);assert.equal(merged.entries.a.count,1);assert.equal(merged.entries.b.count,3);assert.equal(merged.preferredArtist,'Escolha manual');assert.equal(local.entries.b,undefined);
  assert.deepEqual(mergeListeningHistory(merged,native),merged);
});
test('the native signature probe reads FLAC STREAMINFO and safely handles ID3, corruption and actual MP3',async()=>{
  const dir=await mkdtemp(path.join(tmpdir(),'onda-format-'));
  try{execFileSync('java',['-m','jdk.compiler/com.sun.tools.javac.Main','--release','8','-d',dir,path.join(root,'app/src/main/java/com/interbus/ondaplayer/AudioFileProbe.java'),path.join(root,'tests/java/AudioFileProbeTest.java')]);assert.match(execFileSync('java',['-cp',dir,'com.interbus.ondaplayer.AudioFileProbeTest',path.join(root,'tests/fixtures/probe-24bit.flac')],{encoding:'utf8'}),/passed/);}finally{await rm(dir,{recursive:true,force:true});}
});
