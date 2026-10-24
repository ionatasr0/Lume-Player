import test from 'node:test';
import assert from 'node:assert/strict';
import {formatListening,formatShort,cleanReport,chartBars,periodPhrase} from '../app/src/main/assets/www/android-sua-onda.js';
import {formatBytes,vaultCandidates,vaultPayload,vaultSummary,cleanReport as cleanVault} from '../app/src/main/assets/www/android-vault.js';

test('Sua Onda formats listening time in friendly Portuguese',()=>{
  assert.equal(formatListening(42*3600000+18*60000),'42 horas e 18 minutos');
  assert.equal(formatListening(3600000),'1 hora');
  assert.equal(formatListening(3660000),'1 hora e 1 minuto');
  assert.equal(formatListening(35*60000),'35 minutos');
  assert.equal(formatListening(20000),'menos de 1 minuto');
  assert.equal(formatListening(0),'0 minutos');
  assert.equal(formatListening(1234*3600000),'1.234 horas');
  assert.equal(formatShort(3*3600000+5*60000),'3 h 05 min');assert.equal(formatShort(12*60000),'12 min');
  assert.equal(periodPhrase('month'),'neste mês');assert.equal(periodPhrase('nope'),'neste mês');
});
test('Sua Onda report is sanitized and charts stay light',()=>{
  const r=cleanReport({period:'week',totalMs:-5,tracks:'x',series:[{key:20261019,ms:600000}],from:20261018},'week');
  assert.equal(r.totalMs,0);assert.deepEqual(r.tracks,[]);
  const bars=chartBars(r,new Date(2026,9,19,10));assert.equal(bars.length,7);
  assert.equal(bars.find(b=>b.current).height,100);assert.equal(bars.filter(b=>b.ms).length,1);
  const year=chartBars(cleanReport({period:'year',series:[{key:20260105,ms:1},{key:20260210,ms:3}]}),new Date(2026,9,19));
  assert.equal(year.length,10);assert.equal(year[1].height,100);
  assert.deepEqual(chartBars(cleanReport({period:'today'})),[]);
});
test('Onda Vault never includes demos or videos and reports sizes clearly',()=>{
  const tracks=[{id:'demo-orbita',demo:true},{id:'v',kind:'video'},{id:'a',title:'Faixa',artist:'Artista',format:'FLAC',fileName:'a.flac',file:new Blob(['x'])}];
  assert.deepEqual(vaultCandidates(tracks).map(t=>t.id),['a']);
  assert.deepEqual(vaultPayload(tracks),[{id:'a',title:'Faixa',artist:'Artista',fileName:'a.flac',format:'FLAC'}]);
  assert.equal(formatBytes(0),'0 KB');assert.equal(formatBytes(35*1024*1024),'35 MB');assert.equal(formatBytes(1.5*1024**3),'1,5 GB');
  assert.deepEqual(cleanVault({ids:['ok','../bad',3],bytes:10}).ids,['ok']);
  assert.equal(vaultSummary(cleanVault({ids:['a','b'],bytes:3*1024*1024})).title,'2 músicas guardadas');
  assert.equal(vaultSummary(cleanVault({})).title,'Nenhuma música guardada');
});
import {execFileSync} from 'node:child_process';
import {mkdtempSync} from 'node:fs';
import {tmpdir} from 'node:os';
import path from 'node:path';
import {fileURLToPath} from 'node:url';
const root=path.resolve(path.dirname(fileURLToPath(import.meta.url)),'..');
// Objetivo 2: VaultPolicy e ListenPolicy viraram Kotlin (testes no Gradle); MusicScanPolicy segue em Java.
test('VaultPolicy native rules pass on the JVM',()=>{assertMigrated('VaultPolicy',{functions:['blobName','validBlobName','hex','hasRoom','completeCopy','deleteBlob'],equivalence:'vaultPolicy'});});
test('ListenPolicy native rules pass on the JVM',()=>{assertMigrated('ListenPolicy',{functions:['heardDelta','validPlay','shouldFlush','dayKey'],equivalence:'listenPolicy'});});
for(const [policy,check,expected] of [['MusicScanPolicy','MusicScopeTest',/Whole-device scope checks passed/]]){
  test(`${policy} native rules pass on the JVM`,()=>{
    const out=mkdtempSync(path.join(tmpdir(),'onda-'));
    try{execFileSync('java',['-m','jdk.compiler/com.sun.tools.javac.Main','--release','8','-d',out,path.join(root,`app/src/main/java/com/interbus/ondaplayer/${policy}.java`),path.join(root,`tests/java/${check}.java`)],{stdio:'pipe'});}
    catch(error){if(error.code==='ENOENT')return;throw error;}
    assert.match(execFileSync('java',['-cp',out,`com.interbus.ondaplayer.${check}`],{encoding:'utf8'}),expected);
  });
}
import {readFileSync} from 'node:fs';
import {assertMigrated} from './kotlin-migrated.js';
test('APK version in AndroidManifest (used by build.py) matches build.gradle and the bridge',()=>{
  const manifest=readFileSync(path.join(root,'app/src/main/AndroidManifest.xml'),'utf8'),gradle=readFileSync(path.join(root,'app/build.gradle'),'utf8');
  const code=manifest.match(/android:versionCode="(\d+)"/)[1],name=manifest.match(/android:versionName="([^"]+)"/)[1];
  assert.equal(gradle.match(/versionCode (\d+)/)[1],code);assert.equal(gradle.match(/versionName '([^']+)'/)[1],name);
  assert.ok(readFileSync(path.join(root,'app/src/main/java/com/interbus/ondaplayer/MainActivity.java'),'utf8').includes(`return "${name}";`));
  assert.ok(readFileSync(path.join(root,'build.py'),'utf8').includes(`Onda-Player-${name}.apk`));
});
