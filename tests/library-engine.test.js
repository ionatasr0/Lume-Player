import test from 'node:test';
import assert from 'node:assert/strict';
import {execFileSync} from 'node:child_process';
import {mkdtemp,rm} from 'node:fs/promises';
import {tmpdir} from 'node:os';
import path from 'node:path';
import {mergeLibraryRecord,visibleLibraryTracks,createLibraryBridge,planLibraryBatch} from '../app/src/main/assets/www/android-library-engine.js';
import {assertMigrated} from './kotlin-migrated.js';
const entry={id:'a',title:'Nome da tag',artist:'Artista',album:'Álbum',kind:'audio',format:'FLAC',fileName:'a.flac',fileSize:8000,lastModified:3,contentHash:'same',nativeSource:{provider:'document-tree',uri:'content://sd/a',treeUri:'content://sd/tree/Music'},sampleRate:96000,bitDepth:24,availability:'available'};
const recordOf=({url,artwork,...record})=>record;
test('an empty or fully filtered catalog batch never enumerates the collection',()=>{
 const tracks={*[Symbol.iterator](){throw Error('empty updates must not enumerate stored tracks');}};
 assert.deepEqual(planLibraryBatch([],tracks,recordOf),[]);
});
test('batch lookup preserves ID precedence, first hash identity, duplicate order and legacy protection',()=>{
 const first=mergeLibraryRecord(entry),second=mergeLibraryRecord({...entry,id:'b'}),legacy={id:'legacy',file:new Blob(['original'])};
 const tracks=[first,second,legacy];
 const updates=planLibraryBatch([{...entry,id:'b',title:'by ID'},{...entry,id:'alias',title:'by hash'},{...entry,id:'alias',title:'discard duplicate'},{...entry,id:'legacy',title:'do not relink'}],tracks,recordOf);
 assert.deepEqual(updates.map(x=>x.record.id),['b','a']);assert.equal(updates[0].old,second);assert.equal(updates[1].old,first);
 assert.equal(updates[1].record.title,'by hash');assert.equal(tracks[0].title,'Nome da tag');assert.equal(tracks.length,3);
});
test('batch planning preserves personal edits and omits unchanged replayed records',()=>{
 const old=mergeLibraryRecord(entry),edited={...old,title:'Meu título',metadataEditedAt:7,cover:new Blob(['my cover'])};
 assert.deepEqual(planLibraryBatch([entry],[old],recordOf),[]);
 const [update]=planLibraryBatch([{...entry,title:'new tag',fileSize:9000}],[edited],recordOf);
 assert.equal(update.record.id,'a');assert.equal(update.record.title,'Meu título');assert.equal(update.record.cover,edited.cover);assert.equal(update.old,edited);
 assert.equal(edited.fileSize,8000);assert.equal(update.record.fileSize,9000);
});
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
test('native incremental, interval, overlap and interruption decisions run on the JVM',()=>{
  assertMigrated('LibraryScanPolicy',{functions:['identity','unchanged','due','audio','unwanted','missingAllowed'],equivalence:'libraryScanPolicy'});
});

test('journal batches are acknowledged only after durable UI writes and replay failures remain unacknowledged',async()=>{
 const acknowledgements=[];let request;
 const native={libraryStatus(){},syncLibrary:id=>{request=id;},acknowledgeLibraryChanges:seq=>acknowledgements.push(seq)};
 const bridge=createLibraryBridge(native);let commit;
 const done=bridge.sync(false,false,{batch:()=>new Promise(resolve=>{commit=resolve;})});
 globalThis.__ondaLibraryEvent({requestId:request,type:'batch',items:[entry],sequence:17});
 globalThis.__ondaLibraryEvent({requestId:request,type:'done',skipped:true});
 await new Promise(resolve=>setTimeout(resolve,0));assert.deepEqual(acknowledgements,[]);commit();assert.equal((await done).received,true);assert.deepEqual(acknowledgements,['17']);
 const failed=bridge.sync(false,false,{batch:()=>{throw Error('quota');}});
 globalThis.__ondaLibraryEvent({requestId:request,type:'batch',items:[entry],sequence:18});globalThis.__ondaLibraryEvent({requestId:request,type:'done'});
 await assert.rejects(failed,/quota/);assert.deepEqual(acknowledgements,['17']);
});
test('unsolicited observer updates preserve ordering and acknowledge successful persistence',async()=>{
 const order=[],acks=[];const native={libraryStatus(){},syncLibrary(){},acknowledgeLibraryChanges:seq=>acks.push(seq)};
 let completed;const done=new Promise(resolve=>completed=resolve);
 createLibraryBridge(native,{batch:async items=>{await new Promise(resolve=>setTimeout(resolve,2));order.push(items[0]);},complete:completed});
 for(let n=1;n<=2;n++)globalThis.__ondaLibraryEvent({requestId:'catalog-auto',type:'batch',items:[n],sequence:n});
 globalThis.__ondaLibraryEvent({requestId:'catalog-auto',type:'done'});await done;
 assert.deepEqual(order,[1,2]);assert.deepEqual(acks,['1','2']);
});
