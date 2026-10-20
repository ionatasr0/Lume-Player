import test from 'node:test';
import assert from 'node:assert/strict';
import {execFileSync} from 'node:child_process';
import {mkdtempSync,readFileSync,rmSync} from 'node:fs';
import {tmpdir} from 'node:os';
import path from 'node:path';
import {fileURLToPath} from 'node:url';
import {parseLrc,decodeLyrics,activeLyricIndex,chooseLyricsSource,MAX_LYRICS_CHARS} from '../app/src/main/assets/www/android-lyrics.js';
import {cleanPlayerMode} from '../app/src/main/assets/www/android-player-modes.js';
import {trackArtwork} from '../app/src/main/assets/www/android-vinyl.js';

test('LRC: multiple timestamps, offsets, empty cues and UTF-8 accents',()=>{
  const parsed=parseLrc('\uFEFF[ar:Onda]\r\n[offset:500]\r\n\n[00:01.25][00:05.500] Coração\n[00:03.00]\n[00:04] Música');
  assert.equal(parsed.synced,true);
  assert.deepEqual(parsed.lines,[{time:1.75,text:'Coração'},{time:3.5,text:''},{time:4.5,text:'Música'},{time:6,text:'Coração'}]);
  assert.equal(parseLrc('[offset:-2500]\n[00:01] A').lines[0].time,0);
  assert.equal(decodeLyrics(new Uint8Array([67,111,114,97,231,227,111])),'Coração');
});
test('LRC: plain, malformed, excessively large and unordered input stays bounded',()=>{
  for(const input of [null,{},'', '[ar:empty]', 'a'.repeat(MAX_LYRICS_CHARS+1)])assert.equal(parseLrc(input).lines.length,0);
  assert.equal(parseLrc('[00:78] inválido\n[??] verso').synced,false);
  assert.equal(parseLrc('Há [00:01] uma marca no texto').synced,false);
  assert.deepEqual(parseLrc('[00:10] depois\n[00:02.5] antes').lines.map(l=>l.time),[2.5,10]);
  assert.equal(parseLrc('[00:00]a\n'.repeat(10000)).lines.length,5000);
  assert.deepEqual(parseLrc('Um verso\n\nOutro verso').lines.map(l=>l.text),['Um verso','','Outro verso']);
});
test('source priority: sibling, embedded sync, embedded plain, user; empty sources fall through',()=>{
  const candidates={sidecar:'[00:01]pasta',synced:'[00:02]tag',plain:'texto embutido',user:{text:'texto meu'}};
  assert.equal(chooseLyricsSource(candidates).source,'sidecar');delete candidates.sidecar;
  assert.equal(chooseLyricsSource(candidates).source,'synced');delete candidates.synced;
  assert.equal(chooseLyricsSource(candidates).source,'plain');delete candidates.plain;
  assert.equal(chooseLyricsSource(candidates).source,'user');
  assert.equal(chooseLyricsSource({sidecar:'[ar:empty]',user:{text:'Meu verso'}}).source,'user');
  assert.equal(chooseLyricsSource({}).source,null);
});
test('binary lookup handles seek, duplicated timestamps and 5000 cues',()=>{
  const lines=Array.from({length:5000},(_,i)=>({time:i,text:String(i)}));
  assert.equal(activeLyricIndex(lines,-1),-1);assert.equal(activeLyricIndex(lines,4999.5),4999);
  assert.equal(activeLyricIndex(lines,123.1),123);assert.equal(activeLyricIndex(lines,NaN),-1);
  assert.equal(activeLyricIndex([{time:1},{time:1},{time:2}],1),1);
  assert.equal(activeLyricIndex([{time:null,text:'Texto'}],20),-1);
  assert.equal(cleanPlayerMode('lyrics'),'lyrics');assert.equal(cleanPlayerMode('vinyl'),'vinyl');assert.equal(cleanPlayerMode('unknown'),'classic');
  assert.equal(trackArtwork({artwork:'assets/local-mare.svg'}),'');assert.equal(trackArtwork({artwork:'native-art/a.jpg'}),'native-art/a.jpg');
});
test('native lyric headers read real MP3, FLAC, Vorbis and Opus fixtures on the JVM',()=>{
  const root=fileURLToPath(new URL('../',import.meta.url)),out=mkdtempSync(path.join(tmpdir(),'onda-lyrics-'));
  try{
    execFileSync('java',['-m','jdk.compiler/com.sun.tools.javac.Main','--release','8','-d',out,path.join(root,'app/src/main/java/com/interbus/ondaplayer/LyricsMetadata.java'),path.join(root,'tests/java/LyricsMetadataTest.java')]);
    assert.match(execFileSync('java',['-cp',out,'com.interbus.ondaplayer.LyricsMetadataTest',path.join(root,'tests/fixtures/lyrics')],{encoding:'utf8'}),/Lyrics metadata checks passed/);
  }finally{rmSync(out,{recursive:true,force:true});}
});
test('Android lyrics bridge keeps validation, background IO and read-only SAF boundaries',()=>{
  const read=name=>readFileSync(new URL('../app/src/main/java/com/interbus/ondaplayer/'+name,import.meta.url),'utf8');
  assert.match(read('MainActivity.java'),/readLyrics\(String request,String id\).*validId\(request\).*validId\(id\)/);
  const native=read('NativeLyrics.java');
  assert.match(native,/Executors.newSingleThreadExecutor/);assert.match(native,/"document-tree"\.equals/);
  assert.match(native,/hasTreePermission/);assert.match(native,/belongsToTree/);assert.match(native,/findDocumentPath/);
  assert.doesNotMatch(native,/new MediaPlayer|ContentResolver.*\.update\(|openOutputStream|setDataSource|postDelayed/);
});
