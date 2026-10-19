import test from 'node:test';
import assert from 'node:assert/strict';
import {execFileSync} from 'node:child_process';
import {mkdtemp,rm} from 'node:fs/promises';
import {tmpdir} from 'node:os';
import path from 'node:path';
import {mergeLibraryRecord,visibleLibraryTracks,createLibraryBridge} from '../app/src/main/assets/www/android-library-engine.js';
const entry={id:'a',title:'Nome da tag',artist:'Artista',album:'Álbum',kind:'audio',format:'FLAC',fileName:'a.flac',fileSize:8000,lastModified:3,contentHash:'same',nativeSource:{provider:'document-tree',uri:'content://sd/a',treeUri:'content://sd/tree/Music'},sampleRate:96000,bitDepth:24,availability:'available'};
test('incremental updates retain stable IDs, personal edits and storage references without media copies',()=>{
 const first=mergeLibraryRecord(entry);assert.equal(first.title,entry.title);assert.equal(first.file,undefined);assert.equal(first.url,undefined);
 const edited={...first,title:'Meu nome',metadataEditedAt:7,addedAt:5};
 const next=mergeLibraryRecord({...entry,title:'Nova tag',fileSize:16000,format:'MP3',bitDepth:undefined,availability:'missing'},edited);
 assert.equal(next.id,'a');assert.equal(next.title,'Meu nome');assert.equal(next.metadataEditedAt,7);assert.equal(next.addedAt,5);assert.equal(next.fileSize,16000);assert.equal(next.availability,'missing');assert.equal(next.bitDepth,undefined);
 assert.equal(mergeLibraryRecord({...entry,file:new Blob(['never store']),url:'blob:discard'}).file,undefined);
});
test('modified unedited files refresh tags; deleted files remain in playlists and favorites by the same ID',()=>{
 const old=mergeLibraryRecord(entry),playlist=['a'],favorites=new Set(['a']);
 const next=mergeLibraryRecord({...entry,title:'Nova música',duration:100,availability:'missing'},old);
 assert.equal(next.title,'Nova música');assert.equal(next.duration,100);assert.equal(next.id,playlist[0]);assert.ok(favorites.has(next.id));
 assert.equal(mergeLibraryRecord(entry,{id:'a',file:new Blob(['old'])}),null,'legacy copies require the existing verified linking flow');
});
test('FLAC visibility never mutates database records or playlist membership',()=>{
 const tracks=[entry,{...entry,id:'b',format:'MP3'},{...entry,id:'c',format:'OPUS'}];
 assert.deepEqual(visibleLibraryTracks(tracks,true).map(t=>t.id),['a']);assert.equal(tracks.length,3);assert.equal(visibleLibraryTracks(tracks,false),tracks);
});
test('bridge waits for ordered database batches before completion and surfaces write failures',async()=>{
 const native={libraryStatus(){},syncLibrary(request){setTimeout(()=>{globalThis.__ondaLibraryEvent({requestId:request,type:'batch',items:[1]});globalThis.__ondaLibraryEvent({requestId:request,type:'batch',items:[2]});globalThis.__ondaLibraryEvent({requestId:request,type:'done',status:{count:2}});},0);}};
 const bridge=createLibraryBridge(native),order=[];
 const r=await bridge.sync(true,false,{batch:async items=>{await new Promise(r=>setTimeout(r,5));order.push(items[0]);}});
 assert.deepEqual(order,[1,2]);assert.equal(r.status.count,2);
 await assert.rejects(bridge.sync(true,false,{batch:()=>{throw Error('disk full');}}),/disk full/);
});
test('native incremental, interval, overlap and interruption decisions run on the JVM',async()=>{
 const out=await mkdtemp(path.join(tmpdir(),'onda-library-'));
 try{execFileSync('java',['-m','jdk.compiler/com.sun.tools.javac.Main','--release','8','-d',out,'app/src/main/java/com/interbus/ondaplayer/LibraryScanPolicy.java','tests/java/LibraryScanPolicyTest.java']);assert.match(execFileSync('java',['-cp',out,'com.interbus.ondaplayer.LibraryScanPolicyTest'],{encoding:'utf8'}),/passed/);}finally{await rm(out,{recursive:true,force:true});}
});
