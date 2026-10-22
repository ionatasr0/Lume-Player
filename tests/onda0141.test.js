import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync,mkdtempSync,rmSync} from 'node:fs';
import {execFileSync} from 'node:child_process';
import {tmpdir} from 'node:os';
import path from 'node:path';
import {fileURLToPath} from 'node:url';
import {selectExcerpt,shareable,shareVerses,SHARE_SIZE} from '../app/src/main/assets/www/android-share.js';
import {parseLrc,isPauseText,activeLyricIndex} from '../app/src/main/assets/www/android-lyrics.js';
import {cleanBackground} from '../app/src/main/assets/www/android-ambient.js';
const root=path.resolve(path.dirname(fileURLToPath(import.meta.url)),'..');
test('Share preserves a consecutive range, order and blank lines, limited to four',()=>{
 const lines=['primeiro','','terceiro','quarto','quinto'].map(text=>({text}));
 assert.deepEqual(selectExcerpt(lines,0),['primeiro']);assert.deepEqual(selectExcerpt(lines,3,0),['primeiro','','terceiro','quarto']);
 for(const [a,b] of [[0,4],[-1,1],[2,5],[.5,2],[NaN,1]])assert.deepEqual(selectExcerpt(lines,a,b),[]);
 assert.deepEqual(lines.map(l=>l.text),['primeiro','','terceiro','quarto','quinto']);assert.equal(SHARE_SIZE,1080);
 assert.equal(shareable({source:'sidecar',lines}),true);assert.equal(!!shareable({source:'remote-restricted',lines}),false);
 assert.equal(!!shareable({source:'user',lines:[{text:' '}]}),false);
});
test('ambient preferences preserve explicit off/reduced and migrate unknown values',()=>{
 assert.equal(cleanBackground('off'),'off');assert.equal(cleanBackground('reduced'),'reduced');
 assert.equal(cleanBackground(false),'off','preserve disabled background from the parallel 0.14.1 build');
 for(const value of [null,'','old',true])assert.equal(cleanBackground(value),'dynamic');
});
test('Share file provider rejects traversal, non-images and escaping symbolic links',()=>{
 const out=mkdtempSync(path.join(tmpdir(),'onda-share-java-'));
 try{execFileSync('java',['-m','jdk.compiler/com.sun.tools.javac.Main','--release','8','-d',out,path.join(root,'app/src/main/java/com/interbus/ondaplayer/ShareImagePolicy.java'),path.join(root,'tests/java/ShareImagePolicyTest.java')]);
 assert.match(execFileSync('java',['-cp',out,'com.interbus.ondaplayer.ShareImagePolicyTest'],{encoding:'utf8'}),/boundaries passed/);}finally{rmSync(out,{recursive:true,force:true});}
});
test('release metadata agrees, provider grants read-only images and playback engine is Media3',()=>{
 const read=file=>readFileSync(path.join(root,file),'utf8');const manifest=read('app/src/main/AndroidManifest.xml');
 // 0.14.2.2 Alpha instala por cima da 0.14.2.1 (versionCode 22) com a mesma chave.
 assert.match(manifest,/versionCode="28" android:versionName="0.200.21.10b3"/);assert.match(read('app/build.gradle'),/versionCode 28/);assert.match(read('app/build.gradle'),/versionName '0.200.21.10b3'/);
 assert.equal(JSON.parse(read('package.json')).androidVersion,'0.200.21.10b3');assert.match(read('build.py'),/Onda-Player-0.200.21.10b3.apk/);
 assert.match(read('app/src/main/java/com/interbus/ondaplayer/MainActivity.java'),/return "0\.200\.21\.10b3";/);
 assert.match(manifest,/OndaShareFileProvider[^>]+exported="false"[^>]+grantUriPermissions="true"/);
 const native=read('app/src/main/java/com/interbus/ondaplayer/NativeShare.java');assert.match(native,/Intent.ACTION_SEND/);assert.match(native,/FLAG_GRANT_READ_URI_PERMISSION/);assert.doesNotMatch(native,/GRANT_WRITE_URI_PERMISSION|MediaPlayer|PlaybackService/);
 assert.match(read('app/src/main/java/com/interbus/ondaplayer/PlaybackService.java'),/extends MediaSessionService/);
});

// 0.14.2 — pausas da letra
test('pauses: empty or punctuation-only cues stay on the timeline as compact pauses',()=>{
  for(const t of ['','...','…','—','-','♪','♫','•',' ♪ ♪ ','( ... )'])assert.equal(isPauseText(t),true,JSON.stringify(t));
  for(const t of ['Oi','3','Ação…','♪ Lá lá','É'])assert.equal(isPauseText(t),false,t);
  const parsed=parseLrc('[00:01]Primeiro\n[02:05.30]\n[00:03]♪\n[00:04]…\n[00:05]Segundo');
  assert.deepEqual(parsed.lines.map(l=>[l.time,l.text,l.isPause]),[[1,'Primeiro',false],[3,'',true],[4,'',true],[5,'Segundo',false],[125.3,'',true]]);
  // A pausa tira o destaque do verso anterior na hora certa (o índice ativo cai nela).
  assert.equal(parsed.lines[activeLyricIndex(parsed.lines,3.5)].isPause,true);
  assert.equal(parsed.lines[activeLyricIndex(parsed.lines,200)].isPause,true);
  assert.deepEqual(parseLrc('[00:01]•\n[00:02]...').lines.length,2,'só pausas: continua sincronizada');
});
test('Share lists only verses; pauses never count toward the four-line limit',()=>{
  const lines=parseLrc('[00:01]Um\n[00:02]\n[00:03]Dois\n[00:04]♪\n[00:05]Três\n[00:06]Quatro\n[00:07]Cinco').lines;
  const verses=shareVerses(lines);
  assert.deepEqual(verses.map(v=>v.text),['Um','Dois','Três','Quatro','Cinco']);
  assert.deepEqual(selectExcerpt(verses,0,3),['Um','Dois','Três','Quatro']);assert.deepEqual(selectExcerpt(verses,0,4),[]);
  assert.equal(shareable({source:'sidecar',lines:parseLrc('[00:01]\n[00:02]…').lines}),false);
});

// 0.14.2 — o verso não volta para trás
import {advanceClock,BACKWARD_TOLERANCE} from '../app/src/main/assets/www/android-lyrics.js';
test('lyric clock: late native samples are held; real drops, seeks and track changes reset',()=>{
  let shown=NaN;const step=(s,reset)=>shown=advanceClock(shown,s,reset);
  step(10);step(10.5);assert.equal(step(10.3),10.5,'amostra atrasada (VBR) é segurada');assert.equal(step(10.45),10.5);assert.equal(step(10.9),10.9,'alcançou e segue');
  assert.equal(step(10.9-BACKWARD_TOLERANCE-.01),10.9-BACKWARD_TOLERANCE-.01,'queda real > 1,5 s volta');
  step(50);assert.equal(step(49,true),49,'seek, troca de faixa ou toque no verso volta na hora');
  assert.equal(advanceClock(12,NaN),12);
  // Com o relógio monotônico, o índice ativo nunca diminui enquanto toca.
  const lines=[0,2,4,6,8].map(time=>({time,text:'v'+time}));let last=-1;shown=NaN;
  for(const s of [1.9,2.05,1.98,2.4,3.99,3.95,4.01,4.0,6.2,6.1]){const i=activeLyricIndex(lines,step(s));assert.ok(i>=last,`índice voltou em ${s}`);last=i;}
});
