import test from 'node:test';
import assert from 'node:assert/strict';
import {readFile,mkdtemp,rm} from 'node:fs/promises';
import {execFileSync} from 'node:child_process';
import {tmpdir} from 'node:os';
import path from 'node:path';
import {fileURLToPath} from 'node:url';
import {directRecord,commitDirectTracks} from '../app/src/main/assets/www/android-library.js';
import {collectMusic,createNativeDiscovery} from '../app/src/main/assets/www/music-discovery.js';
import {hashBlob} from '../app/src/main/assets/www/content-hash.js';
const root=fileURLToPath(new URL('../',import.meta.url));
const original={id:'device-new',fileName:'Original.flac',title:'File title',artist:'File artist',album:'File album',kind:'audio',mime:'audio/flac',fileSize:4,contentHash:'sha256:'+('a'.repeat(64)),nativeSource:{provider:'document',uri:'content://com.android.externalstorage.documents/document/SD%3AMusic%2FOriginal.flac'}};
const legacy={id:'old-id',title:'Meu título editado',artist:'Meu artista',album:'Meu álbum',metadataEditedAt:123,addedAt:12,color:2,cover:new Blob(['cover']),file:new Blob(['song']),contentHash:original.contentHash};
test('new Android records persist only original references and small metadata, never the audio Blob',()=>{
  const record=directRecord({...original,file:new Blob(['unexpected audio']),url:'blob:test',artwork:'blob:art'});
  assert.equal(record.file,undefined);assert.equal(record.url,undefined);assert.equal(record.artwork,undefined);assert.equal(record.storageVersion,3);assert.equal(record.nativeSource.uri,original.nativeSource.uri);
  assert.throws(()=>directRecord({file:new Blob(['music'])}),/original/);
});
test('linking preserves the exact old ID, user edits and cover, while dropping the legacy audio Blob',()=>{
  const record=directRecord({...original,id:legacy.id,legacyLink:true},legacy);
  assert.equal(record.id,'old-id');assert.equal(record.title,legacy.title);assert.equal(record.album,legacy.album);assert.equal(record.metadataEditedAt,123);assert.equal(record.addedAt,12);assert.equal(record.cover,legacy.cover);assert.equal(record.file,undefined);assert.equal(record.nativeSource.uri,original.nativeSource.uri);
  assert.throws(()=>directRecord({...original,legacyLink:true,contentHash:'wrong'},legacy),/não corresponde/);
});
test('the old Blob is retained until the persistence transaction completes, and native cleanup happens last',async()=>{
  const records=[legacy],journal=[];let complete;
  const saving=commitDirectTracks([{...original,id:legacy.id,legacyLink:true}],{
    getTracks:()=>records,persist:record=>new Promise(resolve=>{journal.push('persist requested');complete=()=>{journal.push('persist complete');resolve();};}),
    apply:record=>{assert.equal(record.file,undefined);journal.push('apply');records[0]=record;},commitLink:id=>journal.push('cleanup '+id)
  });
  await Promise.resolve();assert.equal(records[0].file,legacy.file);assert.deepEqual(journal,['persist requested']);complete();
  const result=await saving;assert.equal(result.linked,1);assert.deepEqual(journal,['persist requested','persist complete','apply','cleanup old-id']);assert.equal(records[0].file,undefined);
});
test('failed or mismatched links cannot discard a legacy file, change the library, or authorize cleanup',async()=>{
  const records=[legacy];let cleaned=0,applied=0;
  const result=await commitDirectTracks([{...original,id:legacy.id,legacyLink:true}],{getTracks:()=>records,persist:async()=>{throw Error('full disk');},apply:()=>applied++,commitLink:()=>cleaned++});
  assert.equal(result.failed,1);assert.equal(cleaned,0);assert.equal(applied,0);assert.equal(records[0],legacy);assert.equal(await records[0].file.text(),'song');
  const wrong=await commitDirectTracks([{...original,id:legacy.id,legacyLink:true,contentHash:'changed'}],{getTracks:()=>records,persist:()=>{throw Error('must not persist');},apply:()=>applied++,commitLink:()=>cleaned++});assert.equal(wrong.failed,1);assert.equal(cleaned,0);
});
test('a scan offers legacy matches for relinking while existing direct references remain deduplicated',async()=>{
  const file=new File(['song'],'old.flac'),hash=await hashBlob(file),old={...legacy,file,contentHash:undefined};
  const candidate={...original,path:'Music/Original.flac',fileSize:file.size,contentHash:hash};
  const reviewed=await collectMusic([candidate],{existing:[old],linkLegacy:true,fingerprint:async track=>{track.contentHash=await hashBlob(track.file);return track.contentHash;}});
  assert.deepEqual(reviewed.tracks[0].legacyIds,['old-id']);assert.equal(old.file,file);
  const already=await collectMusic([candidate],{existing:[{...candidate}],linkLegacy:true});assert.equal(already.tracks.length,0);
  const mixed=await collectMusic([candidate],{existing:[{...old,contentHash:hash},{...candidate}],linkLegacy:true});assert.deepEqual(mixed.tracks[0].legacyIds,['old-id']);
});
test('manual selection carries persistent native URIs and migration requests preserve old IDs',async()=>{
  let request,payload;
  const bridge={pickMusicFiles:(id,flac,videos)=>{request=id;assert.equal(flac,false);assert.equal(videos,true);},resolveMusic:(id,json)=>{request=id;payload=JSON.parse(json);},cancelMusicScan(){}};
  const native=createNativeDiscovery(bridge),selected=native.pickFiles(false,true);
  globalThis.__ondaMusicDiscovery({requestId:request,type:'batch',items:[original]});globalThis.__ondaMusicDiscovery({requestId:request,type:'done'});assert.equal((await selected).items[0].nativeSource.provider,'document');
  const linked=native.resolve([{...original,token:'real-token',legacyIds:['old-id','old-2']}]);assert.deepEqual(payload.map(p=>p.id),['old-id','old-2']);assert.ok(payload.every(p=>p.expectedHash===original.contentHash));globalThis.__ondaMusicDiscovery({requestId:request,type:'done'});await linked;
});
test('hundreds of direct entries do not persist large blobs or mutate unrelated legacy records',async()=>{
  const records=[legacy];let bytes=0;
  const entries=Array.from({length:300},(_,i)=>({...original,id:'new-'+i,contentHash:'sha256:'+i.toString(16).padStart(64,'0'),nativeSource:{provider:'document',uri:'content://local/'+i},file:new Blob([new Uint8Array(1024)])}));
  const result=await commitDirectTracks(entries,{getTracks:()=>records,persist:async record=>{assert.equal(record.file,undefined);bytes+=JSON.stringify(record).length;},apply:record=>records.push(record)});
  assert.equal(result.added,300);assert.equal(records[0],legacy);assert.ok(bytes<300000);
});
test('native cleanup and range policies protect the sole remaining copy and stream large originals correctly',async()=>{
  const target=await mkdtemp(path.join(tmpdir(),'onda-direct-'));
  try{
    const sources=['LegacyCopyPolicy.java','NativeMediaRange.java'].map(file=>path.join(root,'app/src/main/java/com/interbus/ondaplayer/',file));
    execFileSync('java',['-m','jdk.compiler/com.sun.tools.javac.Main','--release','8','-d',target,...sources,path.join(root,'tests/java/DirectStoragePolicyTest.java')],{stdio:'pipe'});
    assert.match(execFileSync('java',['-cp',target,'com.interbus.ondaplayer.DirectStoragePolicyTest'],{encoding:'utf8'}),/passed/);
  }finally{await rm(target,{recursive:true,force:true});}
});
test('the APK has no writable audio import bridge or Blob-copy route; explicit file grants and read-only streams replace it',async()=>{
  const [activity,app,media,registry,stream]=await Promise.all(['app/src/main/java/com/interbus/ondaplayer/MainActivity.java','app/src/main/assets/www/app.js','app/src/main/assets/www/android-media.js','app/src/main/java/com/interbus/ondaplayer/NativeMusicFiles.java','app/src/main/java/com/interbus/ondaplayer/NativeMediaStream.java'].map(file=>readFile(path.join(root,file),'utf8')));
  assert.doesNotMatch(activity+media,/beginTrack|appendTrack|finishTrack|abortTrack/);assert.match(activity,/EXTRA_LOCAL_ONLY,true/);assert.match(activity,/takePersistableUriPermission\(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION\)/);assert.match(registry,/getPersistedUriPermissions/);
  const manual=app.slice(app.indexOf('async function importFiles'),app.indexOf('async function trackFingerprint'));
  assert.match(manual,/chooseNativeFiles/);assert.doesNotMatch(manual,/store\.put|fileSignature|readTags|cacheTrack/);
  assert.match(stream,/openAssetFileDescriptor\(uri,"r"\)/);assert.match(stream,/no-store/);assert.doesNotMatch(stream,/FileOutputStream|\.delete\(/);
});
