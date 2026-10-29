import test from 'node:test';
import assert from 'node:assert/strict';
import {execFileSync} from 'node:child_process';
import {mkdtempSync,readFileSync,rmSync} from 'node:fs';
import {tmpdir} from 'node:os';
import path from 'node:path';
import {fileURLToPath} from 'node:url';
import {parseLrc,decodeLyrics,activeLyricIndex,chooseLyricsSource,MAX_LYRICS_CHARS} from '../app/src/main/assets/www/android-lyrics.js';
import {cleanCoverStyle,migratePlayerSettings,presentation,averageColor} from '../app/src/main/assets/www/android-player-modes.js';
import {trackArtwork} from '../app/src/main/assets/www/android-vinyl.js';

test('LRC: multiple timestamps, offsets, empty cues and UTF-8 accents',()=>{
  const parsed=parseLrc('\uFEFF[ar:Onda]\r\n[offset:500]\r\n\n[00:01.25][00:05.500] Coração\n[00:03.00]\n[00:04] Música');
  assert.equal(parsed.synced,true);
  // [offset:+500] = letra 0,5 s mais cedo (especificação LRC); a 0.13 somava e atrasava (corrigido na 0.14.2.2).
  assert.deepEqual(parsed.lines,[{time:.75,text:'Coração',isPause:false},{time:2.5,text:'',isPause:true},{time:3.5,text:'Música',isPause:false},{time:5,text:'Coração',isPause:false}]);
  assert.equal(parseLrc('[offset:2500]\n[00:01] A').lines[0].time,0);assert.equal(parseLrc('[offset:-2500]\n[00:01] A').lines[0].time,3.5);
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
  // 0.14: Capa/Vinil é escolha das Configurações e Letras é um botão; a 0.13 guardava playerMode.
  assert.equal(cleanCoverStyle('vinyl'),'vinyl');assert.equal(cleanCoverStyle('unknown'),'cover');
  assert.deepEqual(migratePlayerSettings({playerMode:'vinyl'}),{coverStyle:'vinyl',lyricsOpen:false});
  assert.deepEqual(migratePlayerSettings({playerMode:'lyrics'}),{coverStyle:'cover',lyricsOpen:true});
  assert.deepEqual(migratePlayerSettings({coverStyle:'vinyl',lyricsOpen:false,playerMode:'lyrics'}),{coverStyle:'vinyl',lyricsOpen:false});
  assert.equal(presentation({coverStyle:'vinyl',lyricsOpen:true}),'lyrics');assert.equal(presentation({coverStyle:'vinyl',lyricsOpen:false}),'vinyl');
  assert.deepEqual(averageColor(new Uint8ClampedArray([200,40,40,255,200,40,40,255])),[200,40,40]);assert.equal(averageColor(new Uint8ClampedArray([0,0,0,0])),null);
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
  const tools=readFileSync(new URL('../app/src/main/kotlin/com/interbus/ondaplayer/NativePlayerTools.kt',import.meta.url),'utf8');
  assert.match(tools,/MainActivity\.validId\(target\)/);assert.match(tools,/repository\.selected\(/);assert.doesNotMatch(read('MainActivity.java'),/public void readLyrics\(/);
  const native=read('NativeLyrics.java');
  assert.match(native,/Executors.newSingleThreadExecutor/);assert.match(native,/LyricsRepository/);
  const repository=readFileSync(new URL('../app/src/main/kotlin/com/interbus/ondaplayer/LyricsRepository.kt',import.meta.url),'utf8');
  assert.match(repository,/Dispatchers.IO/);assert.match(repository,/hasTreePermission/);assert.match(repository,/belongsToTree/);assert.match(repository,/findDocumentPath/);
  assert.doesNotMatch(native,/new MediaPlayer|ContentResolver.*\.update\(|openOutputStream|setDataSource|postDelayed/);
});

// 0.14 — recepção e saudação
import {cleanName,cleanProfile,dayPeriod,greeting,greetingEyebrow} from '../app/src/main/assets/www/android-welcome.js';
test('greeting follows the time of day and the saved name',()=>{
  const at=h=>new Date(2026,9,19,h,30);
  assert.equal(greeting('Jooj',at(15)),'Boa tarde, Jooj');
  assert.equal(greeting('',at(8)),'Bom dia');
  assert.equal(greeting('  Jooj  ',at(21)),'Boa noite, Jooj');
  assert.equal(greeting('Jooj',at(2)),'Boa madrugada, Jooj');
  assert.deepEqual([4,5,11,12,17,18,23].map(h=>dayPeriod(at(h))),['madrugada','manha','manha','tarde','tarde','noite','noite']);
  assert.equal(greetingEyebrow(at(2)),'O SOM BAIXINHO É TODO SEU');
  assert.equal(cleanName('<b>Jooj</b>\n'),'bJooj/b');assert.equal(cleanName('a'.repeat(40)).length,24);
  assert.deepEqual(cleanProfile({name:'Jooj',welcomed:true,scope:'device'}),{name:'Jooj',welcomed:true,enabled:false,scope:'device',lastScan:0});
  assert.equal(cleanProfile({enabled:true}).enabled,true,'boas-vindas ligadas nas Configurações');
  assert.deepEqual(cleanProfile(null),{name:'',welcomed:false,enabled:false,scope:'folders',lastScan:0});
});
