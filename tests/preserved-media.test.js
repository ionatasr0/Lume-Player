import test from 'node:test';
import assert from 'node:assert/strict';
import {execFileSync} from 'node:child_process';
import {mkdtemp,rm} from 'node:fs/promises';
import {tmpdir} from 'node:os';
import path from 'node:path';
import {mergePreservedRecord,availableMedia} from '../app/src/main/assets/www/preserved-media.js';
import {assertMigrated} from './kotlin-migrated.js';
const entry={id:'a',title:'Nome da tag',artist:'Artista',album:'Álbum',kind:'audio',format:'FLAC',fileName:'a.flac',fileSize:8000,lastModified:3,contentHash:'same',nativeSource:{provider:'document-tree',uri:'content://sd/a',treeUri:'content://sd/tree/Music'},sampleRate:96000,bitDepth:24,availability:'available'};
test('incremental updates retain stable IDs, personal edits and storage references without media copies',()=>{
 const first=mergePreservedRecord(entry);assert.equal(first.title,entry.title);assert.equal(first.file,undefined);assert.equal(first.url,undefined);
 const edited={...first,title:'Meu nome',metadataEditedAt:7,addedAt:5};
 const next=mergePreservedRecord({...entry,title:'Nova tag',fileSize:16000,format:'MP3',bitDepth:undefined,availability:'missing'},edited);
 assert.equal(next.id,'a');assert.equal(next.title,'Meu nome');assert.equal(next.metadataEditedAt,7);assert.equal(next.addedAt,5);assert.equal(next.fileSize,16000);assert.equal(next.availability,'missing');assert.equal(next.bitDepth,undefined);
 assert.equal(mergePreservedRecord({...entry,file:new Blob(['never store']),url:'blob:discard'}).file,undefined);
});
test('modified unedited files refresh tags; deleted files remain in playlists and favorites by the same ID',()=>{
 const old=mergePreservedRecord(entry),playlist=['a'],favorites=new Set(['a']);
 const next=mergePreservedRecord({...entry,title:'Nova música',duration:100,availability:'missing'},old);
 assert.equal(next.title,'Nova música');assert.equal(next.duration,100);assert.equal(next.id,playlist[0]);assert.ok(favorites.has(next.id));
 assert.equal(mergePreservedRecord(entry,{id:'a',file:new Blob(['old'])}),null,'legacy copies require the existing verified linking flow');
});
test('FLAC visibility never mutates database records or playlist membership',()=>{
 const tracks=[entry,{...entry,id:'b',format:'MP3'},{...entry,id:'c',format:'OPUS'}];
 assert.deepEqual(availableMedia(tracks,true).map(t=>t.id),['a']);assert.equal(tracks.length,3);assert.equal(availableMedia(tracks,false),tracks);
});
