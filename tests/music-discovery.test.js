import test from 'node:test';
import assert from 'node:assert/strict';
import {createHash} from 'node:crypto';
import {readFile} from 'node:fs/promises';
import {collectMusic,eligibleAudio,unwantedPath,walkMusicDirectory,nativeDiscoveryAvailable,createNativeDiscovery} from '../app/src/main/assets/www/music-discovery.js';
import {hashBlob,Sha256} from '../app/src/main/assets/www/content-hash.js';
const file=(name,bytes='song bytes',type='')=>new File([bytes],name,{type,lastModified:1234});

test('FLAC is the identification default; disabling it accepts supported audio and excludes videos',()=>{
  assert.equal(eligibleAudio(file('Forró.FLAC')),true);
  assert.equal(eligibleAudio(file('forro.mp3')),false);
  assert.equal(eligibleAudio(file('renamed','abc','audio/x-flac')),true);
  for(const extension of ['flac','mp3','wav','m4a','ogg','opus','aiff','aac'])assert.equal(eligibleAudio(file('song.'+extension),{flacOnly:false}),true,extension);
  for(const name of ['movie.mp4','document.pdf','song.flac.part'])assert.equal(eligibleAudio(file(name),{flacOnly:false}),false,name);
});
test('automatic directory identification stays inside Music/Download and excludes message, recording and temporary paths',()=>{
  for(const path of ['Music/Album/01.flac','Download/forro.flac','Downloads/Album/x.flac'])assert.equal(eligibleAudio(file('x.flac'),{path,directory:true}),true,path);
  for(const path of ['MusicOld/x.flac','Documents/Music/x.flac','Android/media/a.flac','Music/../x.flac','Music/.cache/x.flac','Download/Telegram/x.flac','Music/WhatsApp Audio/x.flac','Music/Recordings/x.flac','Download/Gravações/x.flac','Download/PTT-20261018.flac','Music/AUD-20261018-WA0001.mp3'])assert.equal(eligibleAudio(file(path.split('/').at(-1)),{path,directory:true,flacOnly:false}),false,path);
  assert.equal(unwantedPath('Music/Belchior/Como nossos pais.flac'),false);
});
test('directory traversal rejects another root and never enters excluded subfolders',async()=>{
  let opened=false;
  const audio={name:'song.flac',kind:'file',getFile:async()=>file('song.flac')};
  const blocked={name:'WhatsApp',kind:'directory',async *values(){opened=true;yield audio;}};
  const root={name:'Music',kind:'directory',async *values(){yield blocked;yield audio;}};
  const results=[];for await(const item of walkMusicDirectory(root))results.push(item);
  assert.equal(opened,false);assert.equal(results.length,1);assert.equal(results[0].path,'Music/song.flac');
  await assert.rejects(async()=>{for await(const entry of walkMusicDirectory({...root,name:'Documents'}))void entry;},/Music ou Download/);
});
test('bounded streaming hashes match SHA-256 including padding boundaries and changes late in a large file',async()=>{
  for(const size of [0,1,55,56,63,64,65,127,128,524300]){
    const bytes=Buffer.alloc(size,71);const hash=new Sha256();for(let p=0;p<size;p+=19)hash.update(bytes.subarray(p,p+19));
    const expected='sha256:'+createHash('sha256').update(bytes).digest('hex');
    assert.equal(hash.digest(),expected);assert.equal(await hashBlob(new Blob([bytes])),expected);
  }
  const a=Buffer.alloc(600000,42),b=Buffer.from(a);b[400001]=43;
  assert.notEqual(await hashBlob(new Blob([a])),await hashBlob(new Blob([b])));
});
test('identification filters before reading and detects renamed duplicates in the batch and the existing library',async()=>{
  const existingFile=file('old.flac','unchanged content'),existing=[{id:'old',file:existingFile,fileName:'old.flac',title:'User edit',album:'Custom',metadataEditedAt:123}];
  const forbidden=file('not-selected.mp3');forbidden.arrayBuffer=()=>{throw Error('FLAC filter must skip before reading');};
  const sources=[{file:forbidden},{file:file('renamed.flac','unchanged content')},{file:file('new.flac','new track')},{file:file('new copy.flac','new track')}];
  const result=await collectMusic(sources,{existing});
  assert.equal(result.tracks.length,1);assert.equal(result.tracks[0].fileName,'new.flac');assert.equal(result.stats.duplicates,2);assert.equal(result.stats.excluded,1);
  assert.equal(existing[0].title,'User edit');assert.equal(existing[0].album,'Custom');assert.equal(await existingFile.text(),'unchanged content');
});
test('native candidates preserve original content URIs, metadata and content deduplication against web imports',async()=>{
  const blob=file('song.flac','same audio');const hash=await hashBlob(blob);
  const original={id:'native-a',fileName:'song.flac',mime:'audio/flac',fileSize:blob.size,title:'Title',artist:'Artist',album:'Album',duration:185,nativeSource:{provider:'mediastore',uri:'content://media/external_primary/audio/media/31'},path:'Music/Album/song.flac',contentHash:hash};
  const duplicate=await collectMusic([original],{existing:[{id:'web',file:blob}]});assert.equal(duplicate.tracks.length,0);assert.equal(duplicate.stats.duplicates,1);
  const result=await collectMusic([original]);assert.equal(result.tracks[0].nativeSource.uri,original.nativeSource.uri);assert.equal(result.tracks[0].duration,185);assert.equal(result.tracks[0].album,'Album');assert.equal(result.tracks[0].file,undefined);
});
test('an unindexed SD folder uses the native folder request and retains its document reference without a Blob',async()=>{
  let requestId,flacFilter;
  const bridge={scanMusic(){},scanMusicFolder:(id,flac)=>{requestId=id;flacFilter=flac;},resolveMusic(){},cancelMusicScan(){}};
  const native=createNativeDiscovery(bridge),result=native.scanFolder(true);
  const track={id:'sd-1',token:'native-token',fileName:'Belchior.flac',mime:'audio/flac',fileSize:123,contentHash:'sha256:from-native-sd',title:'Como nossos pais',artist:'Belchior',album:'Alucinação',duration:258,path:'Music/Belchior/Belchior.flac',storageLabel:'Cartão SD',nativeSource:{provider:'document-tree',uri:'content://com.android.externalstorage.documents/tree/7A2B-1F4C%3AMusic/document/7A2B-1F4C%3AMusic%2FBelchior%2FBelchior.flac',treeUri:'content://com.android.externalstorage.documents/tree/7A2B-1F4C%3AMusic'}};
  globalThis.__ondaMusicDiscovery({requestId,type:'batch',items:[track]});globalThis.__ondaMusicDiscovery({requestId,type:'done',folders:1,volumes:0});
  const scanned=await result;assert.equal(flacFilter,true);assert.equal(scanned.folders,1);
  const reviewed=await collectMusic(scanned.items,{directory:true});assert.equal(reviewed.tracks.length,1);assert.equal(reviewed.tracks[0].nativeSource.provider,'document-tree');assert.equal(reviewed.tracks[0].file,undefined);assert.equal(reviewed.tracks[0].storageLabel,'Cartão SD');
  const rescan=await collectMusic(scanned.items,{directory:true,existing:reviewed.tracks});assert.equal(rescan.tracks.length,0);assert.equal(rescan.stats.duplicates,1);
});
test('repeated scans find new songs without changing existing selections, favorites, queues or user edits',async()=>{
  const first=await collectMusic([{file:file('one.flac','first')},{file:file('two.flac','second')}]);
  const existing=first.tracks.map((track,i)=>({...track,id:String(i),title:'Edited '+i})),before=structuredClone(existing);
  const result=await collectMusic([{file:file('one renamed.flac','first')},{file:file('two.flac','second')},{file:file('three.flac','third')}],{existing});
  assert.equal(result.tracks.length,1);assert.equal(result.stats.duplicates,2);assert.deepEqual(existing,before);
});
test('cancellation stops traversal and hashing and leaves the library untouched',async()=>{
  const controller=new AbortController();controller.abort();
  await assert.rejects(collectMusic([{file:file('x.flac')}],{signal:controller.signal}),{name:'AbortError'});
  await assert.rejects(hashBlob(new Blob(['audio']),{signal:controller.signal}),{name:'AbortError'});
});
test('hundreds of files are identified in one batch and a later scan yields only new music',async()=>{
  const sources=Array.from({length:320},(_,i)=>({file:file(`Song ${i}.flac`,`unique lossless track ${i}`)}));
  const first=await collectMusic(sources);assert.equal(first.tracks.length,320);
  const existing=first.tracks.map((track,i)=>({...track,id:String(i)}));
  const second=await collectMusic([...sources,{file:file('new.flac','a new musical track')}],{existing});
  assert.equal(second.stats.duplicates,320);assert.equal(second.tracks.length,1);
});
test('native capability is real, batched, permission-aware and cancellable',async()=>{
  assert.equal(nativeDiscoveryAvailable(undefined),false);assert.equal(nativeDiscoveryAvailable({version:()=> 'old APK'}),false);
  let request,cancelled;
  const bridge={scanMusic:(id,flac)=>{request={id,flac};},resolveMusic(){},cancelMusicScan:id=>{cancelled=id;}};
  assert.equal(nativeDiscoveryAvailable(bridge),true);
  const native=createNativeDiscovery(bridge),promise=native.scan(true);
  globalThis.__ondaMusicDiscovery({requestId:request.id,type:'batch',items:[{id:'a'}]});
  globalThis.__ondaMusicDiscovery({requestId:request.id,type:'done',stats:{examined:1}});
  assert.equal((await promise).items[0].id,'a');assert.equal(request.flac,true);
  const denied=native.scan(false);globalThis.__ondaMusicDiscovery({requestId:request.id,type:'error',code:'permission',message:'Permission denied'});await assert.rejects(denied,{code:'permission'});
  const controller=new AbortController(),cancel=native.scan(true,{signal:controller.signal});controller.abort();await assert.rejects(cancel,{name:'AbortError'});assert.equal(cancelled,request.id);
});
test('discovery assets are shipped offline and only confirmation writes to the library',async()=>{
  const [app,ui,sw]=await Promise.all(['app.js','music-discovery-ui.js','sw.js'].map(name=>readFile(new URL('../app/src/main/assets/www/'+name,import.meta.url),'utf8')));
  for(const asset of ['content-hash.js','music-discovery.js','music-discovery-ui.js','music-discovery.css'])assert.ok(sw.includes("'"+asset+"'"));
  assert.match(ui,/Filtrar FLAC/);assert.match(ui,/id="discovery-flac" checked/);assert.match(app,/async function addIdentifiedTracks/);
  const write=app.slice(app.indexOf('async function addIdentifiedTracks'),app.indexOf('async function removeTrack'));
  assert.ok(write.indexOf("store.put")<write.indexOf('state.tracks.push'));
  assert.doesNotMatch(write,/state\.favorites\s*=|state\.queue\s*=|playlists\.(?:restore|forgetTrack)/);
});
